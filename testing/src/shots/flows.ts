import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { Locator, Page } from "playwright-core";
import { z } from "zod";
import { AiEndpoints } from "../lib/ai-contract";
import { AI_STUB_PROVIDER, AiStub } from "../lib/ai-stub";
import { throwIfCancelled } from "../lib/cancellation";
import { Endpoints, LOGIN_CODE_LINE, loginCodeIn } from "../lib/contract";
import { HttpStatus, jsonArray, jsonField, jsonObject, jsonString, type HttpMethod, type HttpResult, type SessionCredentials } from "../lib/http";
import { AUTOMOD_SUBJECT, AutomodDecisions, LiveEndpoints } from "../lib/live-contract";
import type { Logger } from "../lib/log";
import { REPO_ROOT } from "../lib/paths";
import { errorMessage, sleep, writeJson, writeText } from "../lib/util";
import { EXAMPLE_PLAYER, seedPlayers } from "../seed/dataset";
import { APPLIED_SUSPECT, DISMISSED_SUSPECT, type AutomodSuspect } from "./automod";
import type { ShotsBackend } from "./backend";
import { MOBILE, ShotBrowser } from "./capture";
import { flowReport, type FlowResult, type FlowRun } from "./flow-panels";
import { findInJson } from "./json";
import { VARIANTS } from "./screens";

const STEP_TIMEOUT_MS = 15_000;
const POLL_MS = 200;
const DESKTOP_DARK = VARIANTS.find((variant) => variant.id === "dark-desktop");
const LOCALE_FILE = join(REPO_ROOT, "panel", "client", "src", "locales", "en.json");
const LOCALE = z.record(z.string(), z.unknown());

export function localeLookup(): (key: string, values?: Readonly<Record<string, string>>) => string {
  const root: unknown = LOCALE.parse(JSON.parse(readFileSync(LOCALE_FILE, "utf8")));
  return (key, values = {}) => {
    let current: unknown = root;
    for (const part of key.split(".")) current = jsonField(current, part);
    if (typeof current !== "string") throw new Error(`the panel locale has no string ${key}`);
    return current.replace(/\{\{(\w+)\}\}/g, (placeholder, name: string) => values[name] ?? placeholder);
  };
}

export class FlowContext {
  readonly backend: ShotsBackend;
  readonly t = localeLookup();
  private readonly browser: ShotBrowser;
  private readonly owner: SessionCredentials;
  readonly pages: Page[] = [];

  constructor(backend: ShotsBackend, browser: ShotBrowser, owner: SessionCredentials) {
    this.backend = backend;
    this.browser = browser;
    this.owner = owner;
  }

  async page(signedIn: boolean): Promise<Page> {
    if (DESKTOP_DARK === undefined) throw new Error("the dark desktop variant is missing");
    const context = await this.browser.context(DESKTOP_DARK, signedIn ? this.owner : null);
    const page = await context.newPage();
    page.setDefaultTimeout(STEP_TIMEOUT_MS);
    page.on("dialog", (dialog) => {
      dialog.accept().catch(() => undefined);
    });
    this.pages.push(page);
    return page;
  }

  async open(page: Page, path: string): Promise<void> {
    await page.goto(`${this.backend.origin}${path}`, { waitUntil: "load" });
  }

  async api(path: string, method: HttpMethod = "GET", json?: unknown): Promise<HttpResult> {
    const instance = this.backend.instance();
    return this.backend.request(async () => instance.api(path, json === undefined ? { method } : { method, json }));
  }

  async minecraft(path: string, json: unknown): Promise<unknown> {
    const instance = this.backend.instance();
    const result = await this.backend.request(async () => instance.apiWithCredentials(path, { method: "POST", json, auth: "api-key" }));
    if (result.status !== HttpStatus.ok && result.status !== HttpStatus.created) throw new Error(`${path} answered ${String(result.status)}: ${result.text.slice(0, 200)}`);
    return result.json;
  }

  async ticketIdWithSubject(subject: string): Promise<string> {
    const list = await this.api("/v1/panel/tickets?limit=50");
    const ticket = findInJson(list.json, (candidate) => jsonString(candidate, "subject") === subject);
    const id = jsonString(ticket, "id");
    if (id === null) throw new Error(`no ticket with the subject "${subject}"`);
    return id;
  }

  async playerText(uuid: string): Promise<string> {
    return (await this.api(`/v1/panel/players/${encodeURIComponent(uuid)}`)).text;
  }

  async loginCode(email: string, since: string): Promise<string> {
    const line = await this.backend.log.waitFor(LOGIN_CODE_LINE, { since, timeoutMs: STEP_TIMEOUT_MS });
    const code = loginCodeIn(line.text, email);
    if (code === null) throw new Error("the login code line was for another address");
    return code;
  }
}

function expect(condition: boolean, message: string): void {
  if (!condition) throw new Error(message);
}

async function visible(locator: Locator): Promise<void> {
  await locator.first().waitFor({ state: "visible" });
}

async function saveSettings(page: Page, context: FlowContext): Promise<void> {
  await page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true }).click();
  const refusal = page.locator("li", { hasText: context.t("toast.saveFailed") }).first();
  const settled = page.getByText(context.t("settings.saveBar.unsaved")).waitFor({ state: "hidden" }).then(() => null);
  const refused = refusal.waitFor({ state: "visible" }).then(async () => refusal.innerText());
  settled.catch(() => undefined);
  refused.catch(() => undefined);
  const outcome = await Promise.race([settled, refused]);
  if (outcome !== null) throw new Error(`the save was refused: ${outcome.replace(/\s+/g, " ").trim()}`);
}

async function shownInScrollContainer(page: Page, text: string): Promise<boolean> {
  const item = page.getByText(text).first();
  const container = page.locator("div.overflow-y-auto", { has: item }).last();
  const [itemBox, containerBox] = await Promise.all([item.boundingBox(), container.boundingBox()]);
  if (itemBox === null || containerBox === null) return false;
  return itemBox.y >= containerBox.y - 1 && itemBox.y + itemBox.height <= containerBox.y + containerBox.height + 1;
}

async function eventually(check: () => Promise<boolean>, message: string): Promise<void> {
  const deadline = Date.now() + STEP_TIMEOUT_MS;
  while (Date.now() < deadline) {
    if (await check()) return;
    await sleep(POLL_MS);
  }
  throw new Error(message);
}

export interface Flow {
  name: string;
  run(context: FlowContext): Promise<void>;
}

const OTHER_PLAYER = seedPlayers().find((player) => player.name === "TNTnoob");
const PARDONED_PLAYER = seedPlayers().find((player) => player.name === "OakLeaf");

const SIGN_IN: Flow = {
  name: "sign in with an email code",
  async run(context) {
    const page = await context.page(false);
    await context.open(page, "/panel/auth");
    await page.getByRole("textbox", { name: context.t("auth.email") }).fill("owner@modl.test");
    const since = await context.backend.log.mark();
    await page.getByRole("button", { name: context.t("auth.sendCode") }).click();
    const code = await context.loginCode("owner@modl.test", since);
    await page.getByRole("textbox", { name: context.t("auth.verificationCode") }).fill(code);
    await page.getByRole("button", { name: context.t("auth.verifyLogin"), exact: true }).click();
    await page.waitForURL((url) => !url.pathname.startsWith("/panel/auth"));
    await visible(page.getByRole("heading", { name: context.t("dashboard.title") }));
  },
};

const PLAYER_WINDOW: Flow = {
  name: "a player window shows the punishment history",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, `/panel?player=${EXAMPLE_PLAYER.uuid}`);
    const window = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    await visible(window.getByText("Toxic behaviour toward other players"));
  },
};

const PUNISH: Flow = {
  name: "punish a player from the player window",
  async run(context) {
    const reason = "Flow: muted from the player window";
    const page = await context.page(true);
    await context.open(page, `/panel?player=${EXAMPLE_PLAYER.uuid}`);
    const window = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
    await window.getByRole("tab", { name: context.t("player.tabs.punish") }).click();
    await window.getByRole("button", { name: "Manual Mute", exact: true }).click();
    await window.getByRole("spinbutton", { name: context.t("punishment.duration") }).fill("2");
    await window.getByRole("textbox", { name: context.t("punishment.reason") }).fill(reason);
    await window.getByRole("button", { name: /^Apply/ }).click();
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    await visible(window.getByText(reason));
    await eventually(async () => (await context.playerText(EXAMPLE_PLAYER.uuid)).includes(reason), "the new mute is not on the player");
  },
};

const PUNISH_WITHOUT_REASON: Flow = {
  name: "ban a player without a reason and keep the staff note",
  async run(context) {
    const note = "Flow: banned without a reason";
    const page = await context.page(true);
    await context.open(page, `/panel?player=${EXAMPLE_PLAYER.uuid}`);
    const window = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
    await window.getByRole("tab", { name: context.t("player.tabs.punish") }).click();
    await window.getByRole("button", { name: "Manual Ban", exact: true }).click();
    await window.getByRole("spinbutton", { name: context.t("punishment.duration") }).fill("1");
    await window.getByRole("textbox", { name: context.t("punishment.staffNotes") }).fill(note);
    await window.getByRole("button", { name: /^Apply/ }).click();
    await eventually(async () => (await context.playerText(EXAMPLE_PLAYER.uuid)).includes(note), "the new ban is not on the player");
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    const entry = window.locator("div.rounded-lg.border", { hasText: "Manual Ban" }).first();
    await entry.getByRole("button", { name: context.t("common.showMore") }).click();
    await visible(entry.getByText(note));
  },
};

const TICKET_REPLY: Flow = {
  name: "reply to a ticket",
  async run(context) {
    const reply = "Flow: we restored your items.";
    const attachment = "flow-restored-items.txt";
    const id = await context.ticketIdWithSubject("Lost my items");
    const page = await context.page(true);
    await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
    const send = page.getByRole("button", { name: context.t("ticket.send") });
    const [chooser] = await Promise.all([page.waitForEvent("filechooser"), page.getByRole("button", { name: context.t("upload.attachFiles") }).click()]);
    await chooser.setFiles({ name: attachment, mimeType: "text/plain", buffer: Buffer.from("restored items\n") });
    await visible(page.getByText(context.t("ticket.pendingFile")));
    expect(await send.isDisabled(), "Send is enabled with an attachment and no text");
    await page.getByRole("textbox", { name: context.t("ticket.replyLabel") }).fill(reply);
    await eventually(async () => send.isEnabled(), "Send stays disabled after typing the reply");
    await send.click();
    await eventually(async () => {
      const text = (await context.api(`/v1/panel/tickets/${encodeURIComponent(id)}`)).text;
      return text.includes(reply) && text.includes(attachment);
    }, "the reply with its attachment is not on the ticket");
    await visible(page.getByText(reply));
    await eventually(async () => shownInScrollContainer(page, reply), "the new reply is scrolled out of the ticket's message list");
  },
};

const TICKET_ACCESSIBLE_NAMES: Flow = {
  name: "ticket list controls have names and ticket tabs control their panels",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/tickets");
    const rowBoxes = page.locator("tbody").getByRole("checkbox");
    await visible(rowBoxes);
    const rowNames = await Promise.all((await rowBoxes.all()).map(async (box) => box.getAttribute("aria-label")));
    expect(rowNames.every((name) => name !== null && name.trim() !== ""), "a ticket row checkbox has no accessible name");
    await visible(page.getByRole("button", { name: context.t("tickets.previousPage"), exact: true }));
    await visible(page.getByRole("button", { name: context.t("tickets.nextPage"), exact: true }));
    const id = await context.ticketIdWithSubject("Lost my items");
    await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
    await visible(page.getByRole("tabpanel", { name: context.t("ticket.tabs.conversation") }));
    await page.getByRole("tab", { name: context.t("ticket.tabs.notes") }).click();
    await visible(page.getByRole("tabpanel", { name: context.t("ticket.tabs.notes") }));
  },
};

const LINKED_TICKETS: Flow = {
  name: "the linked tickets form names reports by their full id",
  async run(context) {
    const id = await context.ticketIdWithSubject(`${EXAMPLE_PLAYER.name} is insulting players`);
    const page = await context.page(true);
    await context.open(page, `/panel?player=${EXAMPLE_PLAYER.uuid}`);
    const window = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    const entry = window.locator("div.rounded-lg.border", { hasText: "Toxic behaviour toward other players" }).first();
    await entry.getByRole("button", { name: context.t("common.showMore") }).click();
    await entry.getByRole("button", { name: context.t("player.tabs.tickets"), exact: true }).click();
    await entry.getByRole("button", { name: context.t("player.addTicketNamed").replace("{{ticket}}", id), exact: true }).click();
    await visible(entry.getByText(id));
    await entry.getByRole("button", { name: context.t("common.cancel"), exact: true }).click();
  },
};

const VOICE_EVIDENCE: Flow = {
  name: "listen to the voice clip of a report and see the access recorded",
  async run(context) {
    const id = await context.ticketIdWithSubject(`${EXAMPLE_PLAYER.name} is insulting players`);
    const ticket = (await context.api(`/v1/panel/tickets/${encodeURIComponent(id)}`)).json;
    const clipId = jsonString(findInJson(ticket, (candidate) => jsonString(candidate, "kind") === "MEDIA_KIND_VOICE"), "id");
    expect(clipId !== null, "the seeded report has no voice clip");
    const page = await context.page(true);
    await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
    await page.getByRole("button", { name: context.t("ticket.voice.listen"), exact: true }).click();
    const dialog = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
    await visible(dialog.getByRole("slider", { name: context.t("voiceClip.player.position") }));
    await visible(dialog.getByText(context.t("voiceClip.provenance.reasons.report"), { exact: true }));
    await eventually(async () => {
      const access = (await context.api(`/v1/panel/voice-clips/${encodeURIComponent(clipId ?? "")}/access`)).json;
      return findInJson(access, (candidate) => jsonString(candidate, "access") === "MEDIA_ACCESS_KIND_PLAY") !== null;
    }, "opening the voice clip recorded no play access");
  },
};

const VOICE_LABEL: Flow = {
  name: "label the reported player's voice track and see the label stored",
  async run(context) {
    const id = await context.ticketIdWithSubject(`${EXAMPLE_PLAYER.name} is insulting players`);
    const ticket = (await context.api(`/v1/panel/tickets/${encodeURIComponent(id)}`)).json;
    const clipId = jsonString(findInJson(ticket, (candidate) => jsonString(candidate, "kind") === "MEDIA_KIND_VOICE"), "id") ?? "";
    expect(clipId !== "", "the seeded report has no voice clip");
    const page = await context.page(true);
    await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
    await page.getByRole("button", { name: context.t("ticket.voice.listen"), exact: true }).click();
    const dialog = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
    const verdict = dialog.getByRole("radiogroup", { name: context.t("voiceClip.labels.verdict", { name: EXAMPLE_PLAYER.name }), exact: true });
    await verdict.getByRole("radio", { name: context.t("voiceClip.labels.verdicts.abusive"), exact: true }).click();
    await dialog.getByRole("textbox", { name: context.t("voiceClip.labels.notesFor", { name: EXAMPLE_PLAYER.name }), exact: true }).fill("Flow label");
    await dialog.getByRole("button", { name: context.t("voiceClip.labels.save"), exact: true }).click();
    await eventually(async () => {
      const clip = (await context.api(`/v1/panel/voice-clips/${encodeURIComponent(clipId)}`)).json;
      return findInJson(clip, (candidate) => jsonString(candidate, "verdict") === "VOICE_CLIP_VERDICT_ABUSIVE"
        && jsonString(candidate, "notes") === "Flow label") !== null;
    }, "saving the voice label stored nothing");
  },
};

const REPLAY_FIXTURE = join(REPO_ROOT, "libs", "replay-format", "src", "test", "resources", "fixtures", "v5", "latest.modlreplay");
const SHARE_TOKEN = /\/(?:replay|voice)\/([A-Za-z0-9_-]+)$/;

async function publicStatus(context: FlowContext, path: string): Promise<{ status: number; code: string | null }> {
  const response = await fetch(`${context.backend.baseUrl}${path}`);
  const body: unknown = response.headers.get("content-type")?.includes("json") === true ? await response.json() : null;
  return { status: response.status, code: jsonString(body, "code") };
}

async function createShareLink(page: Page, context: FlowContext, titleKey: string): Promise<string> {
  await page.getByRole("button", { name: context.t(titleKey), exact: true }).click();
  const dialog = page.getByRole("dialog", { name: context.t(titleKey) });
  await dialog.getByRole("button", { name: context.t("media.share.create"), exact: true }).click();
  const link = dialog.getByRole("textbox", { name: context.t("media.share.link") });
  await visible(link);
  const token = SHARE_TOKEN.exec(await link.inputValue())?.[1];
  if (token === undefined) throw new Error("the share dialog showed no share link");
  return token;
}

async function revokeShareLink(page: Page, context: FlowContext, titleKey: string): Promise<void> {
  const dialog = page.getByRole("dialog", { name: context.t(titleKey) });
  await dialog.getByRole("button", { name: context.t("media.share.revoke"), exact: true }).click();
  await page.getByRole("alertdialog").getByRole("button", { name: context.t("media.share.revoke"), exact: true }).click();
  await visible(dialog.getByText(context.t("media.share.revoked"), { exact: true }));
}

async function expectShareGone(context: FlowContext, path: string, code: string): Promise<void> {
  await eventually(async () => {
    const answer = await publicStatus(context, path);
    return answer.status === HttpStatus.notFound && answer.code === code;
  }, `the revoked share ${path} is still served`);
}

async function uploadReplay(context: FlowContext): Promise<string> {
  const bytes = readFileSync(REPLAY_FIXTURE);
  const init = await context.minecraft("/v1/minecraft/replays/upload", {
    mcVersion: "26.1", fileSize: bytes.length, targetUuid: EXAMPLE_PLAYER.uuid, targetName: EXAMPLE_PLAYER.name,
  });
  const replayId = jsonString(init, "replayId");
  const uploadUrl = jsonString(init, "uploadUrl");
  if (replayId === null || uploadUrl === null) throw new Error("the replay upload answered no upload target");
  const headers = new Headers();
  for (const [name, value] of Object.entries(jsonObject(init, "requiredHeaders") ?? {})) if (typeof value === "string") headers.set(name, value);
  const put = await fetch(new URL(uploadUrl, context.backend.baseUrl), { method: "PUT", headers, body: bytes });
  expect(put.ok, `the replay file upload answered ${String(put.status)}`);
  await context.minecraft(`/v1/minecraft/replays/confirm/${encodeURIComponent(replayId)}`, {});
  return replayId;
}

const REPLAY_SHARE: Flow = {
  name: "share a replay, play it logged out, and revoke the link",
  async run(context) {
    const replayId = await uploadReplay(context);
    const page = await context.page(true);
    await context.open(page, `/panel?replay=${encodeURIComponent(replayId)}`);
    const token = await createShareLink(page, context, "media.share.title.replay");
    const path = `/v1/public/replays/shared/${encodeURIComponent(token)}`;
    expect((await publicStatus(context, path)).status === HttpStatus.ok, "the new replay share is not served");
    const visitor = await context.page(false);
    await context.open(visitor, `/replay/${encodeURIComponent(token)}`);
    await eventually(async () => (await visitor.getByText(context.t("media.share.unavailable"), { exact: true }).count()) === 0
      && (await publicStatus(context, `${path}/file`)).status === HttpStatus.ok, "the logged-out visitor cannot load the shared replay");
    await revokeShareLink(page, context, "media.share.title.replay");
    await expectShareGone(context, path, "REPLAY_SHARE_NOT_FOUND");
    await visitor.reload();
    await visible(visitor.getByText(context.t("media.share.unavailable"), { exact: true }));
  },
};

const VOICE_SHARE: Flow = {
  name: "share a voice clip, play it logged out, and revoke the link",
  async run(context) {
    const id = await context.ticketIdWithSubject(`${EXAMPLE_PLAYER.name} is insulting players`);
    const page = await context.page(true);
    await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
    await page.getByRole("button", { name: context.t("ticket.voice.listen"), exact: true }).click();
    const token = await createShareLink(page, context, "media.share.title.voice");
    const path = `/v1/public/voice-clips/shared/${encodeURIComponent(token)}`;
    expect((await publicStatus(context, path)).status === HttpStatus.ok, "the new voice share is not served");
    const visitor = await context.page(false);
    await context.open(visitor, `/voice/${encodeURIComponent(token)}`);
    await visible(visitor.getByRole("slider", { name: context.t("voiceClip.player.position") }));
    await revokeShareLink(page, context, "media.share.title.voice");
    await expectShareGone(context, path, "VOICE_SHARE_NOT_FOUND");
    await visitor.reload();
    await visible(visitor.getByText(context.t("media.share.unavailable"), { exact: true }));
  },
};

const ACCEPT_REPLY = "we have accepted this and the reported player will be receiving a punishment";
const GENERIC_ACCEPTANCE = "Report accepted - punishment has been issued.";

const ACCEPT_REPORT: Flow = {
  name: "accept a chat report and punish from the ticket",
  async run(context) {
    const id = await context.ticketIdWithSubject(`${EXAMPLE_PLAYER.name} is insulting players`);
    const before = await context.playerText(EXAMPLE_PLAYER.uuid);
    const page = await context.page(true);
    await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
    await page.getByRole("combobox", { name: context.t("ticket.replyAction") }).click();
    await page.getByRole("option", { name: "Accept", exact: true }).click();
    await page.getByRole("button", { name: "Chat Abuse", exact: true }).click();
    await page.getByRole("radiogroup", { name: context.t("punishment.severity") }).getByRole("radio", { name: context.t("punishment.severityRegular") }).click();
    await page.getByRole("button", { name: /^Apply/ }).click();
    await eventually(async () => (await context.playerText(EXAMPLE_PLAYER.uuid)).length > before.length, "no punishment was added to the reported player");
    await eventually(async () => jsonField((await context.api(`/v1/panel/tickets/${encodeURIComponent(id)}`)).json, "locked") === true, "the report was not closed by the punishment");
    await visible(page.getByText(context.t("ticket.reopen.locked")));
    const report = (await context.api(`/v1/panel/tickets/${encodeURIComponent(id)}`)).text;
    expect(occurrences(report, ACCEPT_REPLY) === 1, `the report holds the Accept reply ${String(occurrences(report, ACCEPT_REPLY))} times`);
    expect(!report.includes(GENERIC_ACCEPTANCE), "the report was closed with the generic line instead of the drafted Accept reply");
    await visible(page.getByText(ACCEPT_REPLY));
  },
};

async function banToAppeal(context: FlowContext, playerUuid: string, reason: string): Promise<string> {
  const created = await context.minecraft("/v1/minecraft/punishments/dynamic", {
    targetUuid: playerUuid,
    issuerName: "Console",
    type_ordinal: 2,
    reason,
    duration: 7 * 86_400_000,
    console: true,
  });
  const punishmentId = jsonString(created, "punishmentId");
  if (punishmentId === null) throw new Error(`the ban answered without an id: ${JSON.stringify(created).slice(0, 200)}`);
  await context.minecraft("/v1/minecraft/punishments/acknowledge", { punishmentId, playerUuid, success: true });
  return punishmentId;
}

async function appealPublicly(context: FlowContext, visitor: Page, punishmentId: string): Promise<string> {
  await context.open(visitor, "/appeal");
  await visitor.getByRole("textbox", { name: context.t("appeals.punishmentId") }).fill(punishmentId);
  await visitor.getByRole("button", { name: context.t("appeals.checkStatus") }).click();
  await visitor.locator("textarea").first().fill("Flow: I was banned by mistake.");
  await visitor.getByRole("button", { name: context.t("appeals.submitAppeal") }).click();
  await visitor.waitForURL((url) => url.pathname.startsWith("/ticket/"));
  const appealPath = new URL(visitor.url()).pathname;
  return decodeURIComponent(appealPath.slice("/ticket/".length));
}

async function expectFormattedAppealConversation(context: FlowContext, visitor: Page, punishmentId: string): Promise<void> {
  await context.open(visitor, "/appeal");
  await visitor.getByRole("textbox", { name: context.t("appeals.punishmentId") }).fill(punishmentId);
  await visitor.getByRole("button", { name: context.t("appeals.checkStatus") }).click();
  const firstMessage = visitor.locator('[data-modl="message"]').first();
  await visible(firstMessage.getByText("Flow: I was banned by mistake."));
  const shown = await firstMessage.innerText();
  expect(!shown.includes("**"), `the appeal conversation shows raw markdown: ${shown.slice(0, 200)}`);
}

async function replyWithFileOnAppealTicket(context: FlowContext, visitor: Page, appealId: string): Promise<void> {
  const reply = "Flow: here is my proof.";
  const attachment = "flow-proof.txt";
  const [chooser] = await Promise.all([visitor.waitForEvent("filechooser"), visitor.getByRole("button", { name: context.t("upload.attachFiles") }).click()]);
  await chooser.setFiles({ name: attachment, mimeType: "text/plain", buffer: Buffer.from("proof\n") });
  await visible(visitor.getByText(attachment));
  await visitor.getByRole("textbox", { name: context.t("playerTicket.replyLabel") }).fill(reply);
  await visitor.getByRole("button", { name: context.t("playerTicket.sendReply") }).click();
  await eventually(async () => {
    const text = (await context.api(`/v1/panel/tickets/${encodeURIComponent(appealId)}`)).text;
    return text.includes(reply) && text.includes(attachment);
  }, "the player's reply with its attachment is not on the appeal");
}

function occurrences(text: string, needle: string): number {
  return text.split(needle).length - 1;
}

const APPEAL: Flow = {
  name: "appeal a ban publicly and answer it as staff",
  async run(context) {
    if (OTHER_PLAYER === undefined) throw new Error("the seed has no TNTnoob");
    const punishmentId = await banToAppeal(context, OTHER_PLAYER.uuid, "Flow: ban to appeal");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    await replyWithFileOnAppealTicket(context, visitor, appealId);
    const staff = await context.page(true);
    await context.open(staff, `/panel/tickets/${encodeURIComponent(appealId)}`);
    const answer = "Flow: we reviewed the appeal.";
    await staff.getByRole("textbox", { name: context.t("ticket.replyLabel") }).fill(answer);
    await staff.getByRole("button", { name: context.t("ticket.send") }).click();
    await eventually(async () => (await context.api(`/v1/panel/tickets/${encodeURIComponent(appealId)}`)).text.includes(answer), "the staff answer is not on the appeal");
    await visitor.reload();
    await visible(visitor.getByText(answer));
    await expectFormattedAppealConversation(context, visitor, punishmentId);
  },
};

const PARDON_APPEAL: Flow = {
  name: "pardon an appeal from the ticket with one request",
  async run(context) {
    if (PARDONED_PLAYER === undefined) throw new Error("the seed has no OakLeaf");
    const pardonMessage = "we have decided to remove the punishment completely";
    const punishmentId = await banToAppeal(context, PARDONED_PLAYER.uuid, "Flow: ban to pardon on appeal");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    const staff = await context.page(true);
    await context.open(staff, `/panel/tickets/${encodeURIComponent(appealId)}`);
    await staff.getByRole("combobox", { name: context.t("ticket.replyAction") }).click();
    await staff.getByRole("option", { name: "Pardon", exact: true }).click();
    await staff.getByRole("button", { name: context.t("ticket.send") }).click();
    await eventually(async () => jsonField((await context.api(`/v1/panel/tickets/${encodeURIComponent(appealId)}`)).json, "locked") === true, "the appeal was not closed by the pardon");
    const appeal = (await context.api(`/v1/panel/tickets/${encodeURIComponent(appealId)}`)).text;
    expect(occurrences(appeal, pardonMessage) === 1, `the appeal holds the pardon reply ${String(occurrences(appeal, pardonMessage))} times`);
    const player = await context.playerText(PARDONED_PLAYER.uuid);
    expect(occurrences(player, "APPEAL_ACCEPT") === 1, `the ban holds ${String(occurrences(player, "APPEAL_ACCEPT"))} appeal approvals`);
    await visitor.reload();
    await visible(visitor.getByText(pardonMessage));
  },
};

const PHONE_PLAYER = seedPlayers().find((player) => player.name === "RedstoneRex");
const LONGEST_FOOTER_LABEL = "D".repeat(48);
const FOOTER_LINKS_KEPT = 7;
const JSON_OBJECT = z.record(z.string(), z.unknown());
const JSON_LIST = z.array(z.unknown()).catch([]);
const PHONE_LAYOUT_PROBLEM = `(() => {
  const page = document.documentElement;
  if (page.scrollWidth > window.innerWidth) return "the page is " + page.scrollWidth + " px wide in a " + window.innerWidth + " px viewport";
  for (const message of document.querySelectorAll('[data-modl="message"]')) {
    const edge = message.getBoundingClientRect().right + 1;
    for (const part of message.querySelectorAll("*")) {
      if (part.getBoundingClientRect().right > edge) return "a message part runs past the message edge: " + (part.textContent || "").trim().slice(0, 60);
    }
  }
  return "";
})()`;

async function expectFitsPhone(page: Page, where: string): Promise<void> {
  const problem: unknown = await page.evaluate(PHONE_LAYOUT_PROBLEM);
  expect(problem === "", `${where} does not fit a phone: ${typeof problem === "string" ? problem : "the layout check did not answer"}`);
}

async function editHomepageSettings(context: FlowContext, edit: (data: Record<string, unknown>) => Record<string, unknown>): Promise<void> {
  const current = await context.api("/v1/panel/settings/homepage");
  const { cards = [], ...settings } = edit(JSON_OBJECT.parse(jsonField(current.json, "data")));
  const saved = await context.api("/v1/panel/settings/homepage", "PUT", {
    expectedVersion: jsonField(jsonField(current.json, "_meta"), "version") ?? 0,
    settings,
    cardsUpdate: { cards },
  });
  expect(saved.status === HttpStatus.ok, `the homepage settings answered ${String(saved.status)}: ${saved.text.slice(0, 200)}`);
}

async function addLongestFooterLink(context: FlowContext): Promise<void> {
  await editHomepageSettings(context, (data) => {
    const kept = JSON_LIST.parse(data["footerLinks"]).slice(0, FOOTER_LINKS_KEPT);
    return { ...data, footerLinks: [...kept, { label: LONGEST_FOOTER_LABEL, url: "https://example.com/flow", kind: "HOMEPAGE_FOOTER_LINK_KIND_OTHER" }] };
  });
}

const PUBLIC_PAGES_ON_A_PHONE: Flow = {
  name: "public pages: a long footer label and a closed appeal fit a phone screen",
  async run(context) {
    if (PHONE_PLAYER === undefined) throw new Error("the seed has no RedstoneRex");
    await addLongestFooterLink(context);
    const punishmentId = await banToAppeal(context, PHONE_PLAYER.uuid, "Flow: ban to reject on appeal");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    const rejected = await context.api(
      `/v1/panel/players/${encodeURIComponent(PHONE_PLAYER.uuid)}/punishments/${encodeURIComponent(punishmentId)}/modifications`,
      "POST",
      { type: "APPEAL_REJECT", appealTicketId: appealId },
    );
    expect(rejected.status === HttpStatus.ok || rejected.status === HttpStatus.created, `the appeal rejection answered ${String(rejected.status)}: ${rejected.text.slice(0, 200)}`);
    await visitor.setViewportSize(MOBILE);
    await visitor.reload();
    await visible(visitor.locator('[data-modl="message"][data-modl-sender="system"]'));
    await expectFitsPhone(visitor, "the closed appeal");
    await context.open(visitor, "/");
    await visible(visitor.locator('[data-modl="footer-link"]', { hasText: LONGEST_FOOTER_LABEL }));
    await expectFitsPhone(visitor, "the homepage with a 48 character footer label");
  },
};

async function inviteAndAccept(context: FlowContext, email: string, role: string): Promise<Page> {
  const page = await context.page(true);
  await context.open(page, "/panel/settings/members");
  await page.getByRole("button", { name: context.t("settings.staff.invite") }).click();
  const dialog = page.getByRole("dialog").last();
  await dialog.getByRole("textbox", { name: context.t("auth.email") }).fill(email);
  await dialog.getByRole("combobox", { name: context.t("settings.staff.role") }).click();
  await page.getByRole("option", { name: role, exact: true }).click();
  await dialog.getByRole("button", { name: context.t("settings.staff.createInvitation") }).click();
  const link = await page.getByRole("textbox", { name: email }).inputValue();
  expect(link.includes("/accept-invitation?token="), `the invitation link looks wrong: ${link.slice(0, 60)}`);
  const invitee = await context.page(false);
  await invitee.goto(link);
  await invitee.waitForURL((url) => url.pathname.startsWith("/panel") && !url.pathname.startsWith("/panel/auth"), { timeout: 30_000 });
  return invitee;
}

const INVITE: Flow = {
  name: "invite a staff member who accepts the link",
  async run(context) {
    const invitee = await inviteAndAccept(context, "moderator@modl.test", "Moderator");
    const role = await invitee.evaluate(`fetch("/v1/panel/auth/me", { headers: { "X-Modl-Session-Key": localStorage.getItem("modl.sessionKey") || "" } }).then((response) => response.json()).then((profile) => profile.role)`);
    expect(role === "Moderator", `the invitee signed in as ${String(role)}`);
  },
};

async function staffMemberWithEmail(context: FlowContext, email: string): Promise<{ id: string; username: string }> {
  const list = await context.api("/v1/panel/staff");
  const member = findInJson(list.json, (candidate) => jsonString(candidate, "email") === email);
  const id = jsonString(member, "id");
  const username = jsonString(member, "username");
  if (id === null || username === null) throw new Error(`the staff list has no member ${email}`);
  return { id, username };
}

const ROLLED_BACK_PLAYER = seedPlayers().find((player) => player.name === "PixelPanda");

const ROLLBACK_FROM_STAFF_DETAILS: Flow = {
  name: "roll back a punishment from the audit staff details",
  async run(context) {
    if (ROLLED_BACK_PLAYER === undefined) throw new Error("the seed has no PixelPanda");
    const email = "auditor@modl.test";
    await inviteAndAccept(context, email, "Admin");
    const staff = await staffMemberWithEmail(context, email);
    const created = await context.minecraft("/v1/minecraft/punishments/dynamic", {
      targetUuid: ROLLED_BACK_PLAYER.uuid,
      issuerName: staff.username,
      issuerId: staff.id,
      type_ordinal: 1,
      reason: "Flow: mute to roll back",
      duration: 7 * 86_400_000,
    });
    const punishmentId = jsonString(created, "punishmentId");
    if (punishmentId === null) throw new Error(`the mute answered without an id: ${JSON.stringify(created).slice(0, 200)}`);
    const page = await context.page(true);
    await context.open(page, "/panel/audit");
    await page.getByRole("tab", { name: context.t("audit.tabStaff") }).click();
    await page.getByRole("button", { name: staff.username, exact: true }).click();
    const details = page.getByRole("dialog").filter({ hasText: context.t("audit.recentPunishmentsIssued") });
    const row = details.locator("tr", { hasText: ROLLED_BACK_PLAYER.name });
    await row.getByRole("button", { name: context.t("audit.rollbackThisPunishment") }).click();
    const confirmation = page.getByRole("alertdialog", { name: context.t("audit.rollbackThisPunishment") });
    await confirmation.getByRole("textbox", { name: context.t("common.reason") }).fill("Flow: issued in error");
    await confirmation.getByRole("button", { name: context.t("common.confirm"), exact: true }).click();
    await visible(page.locator("li", { hasText: context.t("audit.punishmentRolledBack") }));
    await confirmation.waitFor({ state: "hidden" });
    await visible(details);
    const rolledBack = async () => {
      const report = await context.api(`/v1/panel/audit/staff/${encodeURIComponent(staff.username)}/details?period=30d`);
      return jsonField(findInJson(report.json, (candidate) => jsonString(candidate, "id") === punishmentId), "rolledBack") === true;
    };
    await eventually(rolledBack, "the punishment is not rolled back in the staff details");
  },
};

const MAIL_REFUSED: Flow = {
  name: "settings/email: an unreachable mail server is refused with a message",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/settings/email");
    await page.getByRole("textbox", { name: context.t("settings.mail.host"), exact: true }).fill("smtp.modl.test");
    await page.getByRole("textbox", { name: context.t("settings.mail.from"), exact: true }).fill("panel@modl.test");
    await page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true }).click();
    await visible(page.getByText(context.t("settings.mail.failureConnect")));
    await visible(page.getByText(context.t("settings.saveBar.unsaved")));
  },
};

const DRAFT_ACROSS_LAYOUTS: Flow = {
  name: "settings/profile: an unsaved draft survives the switch to the mobile layout",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/settings/profile");
    const field = page.getByRole("textbox", { name: context.t("settings.panelDisplayName"), exact: true }).first();
    await field.fill("Draft Admin");
    await visible(page.getByText(context.t("settings.saveBar.unsaved")));
    await page.setViewportSize(MOBILE);
    await visible(page.locator('a[href="/panel/settings"]', { hasText: context.t("settings.page.title") }));
    expect((await field.inputValue()) === "Draft Admin", `the draft reads "${await field.inputValue()}" after the layout switch`);
    await visible(page.getByText(context.t("settings.saveBar.unsaved")));
  },
};

const SOURCE_LINK_IN_NAVIGATION: Flow = {
  name: "settings: the source code link sits at the bottom of the navigation on desktop and mobile",
  async run(context) {
    const page = await context.page(true);
    const linkName = { name: context.t("footer.sourceCodeLink"), exact: true };
    await context.open(page, "/panel/settings");
    await visible(page.getByRole("link", linkName));
    await page.setViewportSize(MOBILE);
    const navigationLink = page.getByRole("navigation").getByRole("link", linkName);
    await visible(navigationLink);
    expect((await page.getByRole("link", linkName).count()) === 1, "the source code link is shown more than once on mobile");
    const box = await navigationLink.boundingBox();
    expect(box !== null && box.y + box.height <= MOBILE.height, "the mobile source code link is not on screen in the navigation");
    await page.locator('nav a[href="/panel/tickets"]').click();
    await page.waitForURL((url) => url.pathname === "/panel/tickets");
    await page.getByRole("link", linkName).waitFor({ state: "detached" });
  },
};

const TABLET = { width: 768, height: 1024 } as const;
const NARROWEST_SIDE_MENU = { width: 1024, height: 768 } as const;
const SETTINGS_CONTENT_MIN_WIDTH = 480;

async function settingsContentWidth(page: Page, title: string): Promise<number> {
  const heading = page.getByRole("heading", { name: title, exact: true, level: 2 });
  await visible(heading);
  const box = await heading.locator("xpath=../..").boundingBox();
  return box?.width ?? 0;
}

const SETTINGS_ON_A_TABLET: Flow = {
  name: "settings: a tablet lists the settings first and every width keeps the page readable",
  async run(context) {
    const page = await context.page(true);
    const menu = page.getByRole("navigation", { name: context.t("settings.page.title"), exact: true });
    const storage = context.t("settings.pages.storage");
    await page.setViewportSize(TABLET);
    await context.open(page, "/panel/settings");
    await menu.getByRole("link", { name: storage, exact: true }).click();
    await page.waitForURL((url) => url.pathname === "/panel/settings/storage");
    for (const viewport of [TABLET, NARROWEST_SIDE_MENU]) {
      await page.setViewportSize(viewport);
      const width = await settingsContentWidth(page, storage);
      expect(width >= SETTINGS_CONTENT_MIN_WIDTH, `the storage page is ${String(Math.round(width))} px wide in a ${String(viewport.width)} px viewport`);
    }
    await visible(menu.getByRole("link", { name: storage, exact: true }));
  },
};

const PASSWORD_SIGN_IN_NEEDS_OWNER_PASSWORD: Flow = {
  name: "settings/sign-in: Password cannot be saved while the owner has no password",
  async run(context) {
    const security = await context.api("/v1/panel/auth/security");
    expect(security.status === HttpStatus.ok, `the account security answered ${String(security.status)}`);
    expect(jsonField(security.json, "hasPassword") !== true, "the seeded owner already has a password");
    const page = await context.page(true);
    await context.open(page, "/panel/settings/sign-in");
    await page.getByRole("radio", { name: context.t("settings.signIn.password"), exact: true }).click();
    await visible(page.getByText(context.t("settings.signIn.ownerPasswordRequired"), { exact: true }));
    const save = page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true });
    await visible(save);
    expect(await save.isDisabled(), "Save is enabled for Password while the owner has no password");
  },
};

const ONE_PIXEL_PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

const ARTICLE_IMAGE: Flow = {
  name: "settings/knowledgebase: an image uploaded into a new article shows on its public page",
  async run(context) {
    const title = "Flow: spawn map";
    const image = "flow-spawn.png";
    const page = await context.page(true);
    await context.open(page, "/panel/settings/knowledgebase");
    await page.getByRole("button", { name: context.t("settings.knowledgebase.addArticle"), exact: true }).first().click();
    const dialog = page.getByRole("dialog", { name: context.t("settings.knowledgebase.addArticle") });
    await dialog.getByRole("textbox", { name: context.t("settings.knowledgebase.articleTitle"), exact: true }).fill(title);
    const content = dialog.getByRole("textbox", { name: context.t("markdown.editorLabel"), exact: true });
    await content.fill("The spawn map:");
    await visible(dialog.getByRole("button", { name: context.t("markdown.formattingHelp"), exact: true }));
    const [chooser] = await Promise.all([page.waitForEvent("filechooser"), dialog.getByRole("button", { name: context.t("upload.attachFiles"), exact: true }).click()]);
    await chooser.setFiles({ name: image, mimeType: "image/png", buffer: Buffer.from(ONE_PIXEL_PNG, "base64") });
    await eventually(async () => (await content.inputValue()).startsWith(`The spawn map:\n\n![${image}](`), "the uploaded image was not added to the article text");
    await dialog.getByRole("button", { name: context.t("common.save"), exact: true }).click();
    await dialog.waitFor({ state: "hidden" });
    const article = findInJson((await context.api("/v1/panel/knowledgebase/categories")).json, (candidate) => jsonString(candidate, "title") === title);
    const slug = jsonString(article, "slug");
    if (slug === null) throw new Error("the new article is not in the knowledgebase");
    const visitor = await context.page(false);
    await context.open(visitor, `/article/${encodeURIComponent(slug)}`);
    await visible(visitor.locator(`[data-modl="article-body"] img[alt="${image}"]`));
  },
};

async function showHomepage(context: FlowContext): Promise<void> {
  await editHomepageSettings(context, (data) => ({ ...data, enabled: true }));
}

const HOMEPAGE_OFF: Flow = {
  name: "settings/homepage: with the homepage off the root opens the panel and the knowledgebase stays public",
  async run(context) {
    const owner = await context.page(true);
    await context.open(owner, "/panel/settings/homepage");
    const shown = owner.getByRole("switch", { name: context.t("settings.homepage.enabled"), exact: true });
    await shown.waitFor();
    expect((await shown.getAttribute("aria-checked")) === "true", "the homepage is not shown on the seeded panel");
    try {
      await shown.click();
      await saveSettings(owner, context);
      await owner.getByRole("button", { name: context.t("settings.homepage.openHomepage"), exact: true }).waitFor({ state: "hidden" });
      const audit = await context.api("/v1/panel/logs?limit=20");
      expect(audit.text.includes("Changed the homepage: shown"), "turning the homepage off left no audit entry");
      await context.open(owner, "/panel/settings/theme");
      await visible(owner.getByRole("button", { name: context.t("settings.theme.openKnowledgebase"), exact: true }));
      const visitor = await context.page(false);
      await context.open(visitor, "/");
      await visitor.waitForURL((url) => url.pathname === "/panel/auth");
      await context.open(owner, "/");
      await owner.waitForURL((url) => url.pathname === "/panel");
      await visible(owner.getByRole("heading", { name: context.t("dashboard.title") }));
      await context.open(visitor, "/knowledgebase");
      await visible(visitor.locator('[data-modl="page-title"]'));
      expect(new URL(visitor.url()).pathname === "/knowledgebase", `the knowledgebase moved to ${visitor.url()}`);
    } finally {
      await showHomepage(context);
    }
    const returning = await context.page(false);
    await context.open(returning, "/");
    await visible(returning.locator('[data-modl-page="home"]'));
    expect(new URL(returning.url()).pathname === "/", `the homepage did not come back: ${returning.url()}`);
  },
};

async function holdsFocus(locator: Locator, within: boolean): Promise<boolean> {
  return (await locator.and(locator.page().locator(within ? ":focus-within" : ":focus")).count()) === 1;
}

async function returnsFocusAfterEscape(page: Page, opener: Locator, opened: Locator, what: string): Promise<void> {
  await opener.focus();
  await page.keyboard.press("Enter");
  await visible(opened);
  await eventually(async () => holdsFocus(opened, true), `${what} did not take keyboard focus`);
  await eventually(async () => {
    await page.keyboard.press("Escape");
    return opened.isHidden();
  }, `${what} did not close on Escape`);
  await eventually(async () => holdsFocus(opener, false), `focus did not return to the control that opened ${what}`);
}

const KEYBOARD_FOCUS: Flow = {
  name: "keyboard focus returns to the control that opened a dialog or a player window",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/settings/roles");
    const editRole = page.getByRole("button", { name: context.t("settings.roles.editRole"), exact: true }).first();
    await returnsFocusAfterEscape(page, editRole, page.getByRole("dialog"), "the role editor");
    const deleteRole = page.getByRole("button", { name: context.t("settings.roles.deleteRole"), exact: true }).and(page.locator(":enabled")).first();
    await returnsFocusAfterEscape(page, deleteRole, page.getByRole("alertdialog"), "the delete confirmation");
    await context.open(page, "/panel");
    const recent = page.locator("div", { has: page.getByText(context.t("dashboard.recentPunishments.title"), { exact: true }) }).filter({ has: page.locator("li > button") }).last();
    const row = recent.locator("li > button").first();
    const player = (await row.locator("span").first().innerText()).trim();
    const window = page.getByRole("dialog", { name: player, exact: true });
    await returnsFocusAfterEscape(page, row, window, "the player window");
    await row.focus();
    await page.keyboard.press("Enter");
    await eventually(async () => holdsFocus(window, true), "the reopened player window did not take keyboard focus");
    await page.keyboard.press("Tab");
    expect(await holdsFocus(window, true), "Tab left the player window instead of reaching its controls");
  },
};

const TRANSCRIPTION_TRAINING_PROVIDER: Flow = {
  name: "settings/transcription: a provider that trains on audio is saved and switched on with its acknowledgement",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/settings/transcription");
    await page.getByRole("combobox", { name: context.t("settings.ai.provider"), exact: true }).click();
    await page.getByRole("option", { name: "Mistral", exact: true }).click();
    await page.getByLabel(context.t("settings.ai.apiKey"), { exact: true }).fill("flow-mistral-key-0123456789");
    await page.getByRole("button", { name: context.t("settings.ai.model"), exact: true }).click();
    const search = page.getByRole("combobox", { name: context.t("settings.ai.modelSearch"), exact: true });
    await search.fill("voxtral-mini-latest");
    await search.press("Enter");
    const save = page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true });
    await save.waitFor();
    expect(await save.isDisabled(), "the connection could be saved before the training warning was accepted");
    await page.getByRole("checkbox", { name: context.t("settings.ai.acknowledge"), exact: true }).check();
    await saveSettings(page, context);
    const settings = (await context.api("/v1/panel/settings/transcription")).json;
    expect(jsonString(settings, "activeProvider") === "mistral", "Mistral is not the active transcription provider after one save");
    expect(findInJson(jsonField(settings, "acknowledgements"), (entry) => jsonString(entry, "subject") === "mistral") !== null,
      "the training acknowledgement was not recorded for Mistral");
    await page.reload();
    await page.getByRole("combobox", { name: context.t("settings.ai.provider"), exact: true }).waitFor();
    expect(await page.getByRole("checkbox", { name: context.t("settings.ai.acknowledge"), exact: true }).count() === 0,
      "the training warning asks again after it was accepted for Mistral");
  },
};

const TRANSCRIPTION_SETTINGS = "/v1/panel/settings/transcription";
const TRANSCRIPTION_STUB_PROVIDER = "speaches";

async function withTranscriptionStub(context: FlowContext, run: () => Promise<void>): Promise<void> {
  const activeProvider = jsonString((await expectOk(context, "GET", TRANSCRIPTION_SETTINGS)).json, "activeProvider") ?? "";
  const stub = await AiStub.start(context.backend.project);
  const connection = `${TRANSCRIPTION_SETTINGS}/connections/${TRANSCRIPTION_STUB_PROVIDER}`;
  try {
    await expectOk(context, "PUT", connection, stub.connection({ model: "stub-whisper" }));
    await run();
  } finally {
    await context.api(connection, "DELETE");
    await context.api(TRANSCRIPTION_SETTINGS, "PUT", { activeProvider });
    await AiStub.stop(context.backend.project);
  }
}

const VOICE_REPORTS_SETTINGS: Flow = {
  name: "settings/ai-moderation: report voice transcription is switched on with its acknowledgement and switched off again",
  async run(context) {
    await withTranscriptionStub(context, async () => voiceReportsSettings(context));
  },
};

async function voiceReportsSettings(context: FlowContext): Promise<void> {
  const before = (await context.api("/v1/panel/settings/ai-moderation")).json;
  expect(jsonField(before, "transcriptionReady") === true, "no transcription provider is ready for the voice reports section");
  const page = await context.page(true);
  await context.open(page, "/panel/settings/ai-moderation");
  const mode = page.getByRole("combobox", { name: context.t("settings.tickets.voice.mode.label"), exact: true });
  await mode.click();
  await page.getByRole("option", { name: context.t("settings.tickets.voice.mode.onOpen"), exact: true }).click();
  const save = page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true });
  await save.waitFor();
  expect(await save.isDisabled(), "report transcription could be saved before its warning was accepted");
  await page.getByRole("checkbox", { name: context.t("settings.tickets.voice.acknowledge"), exact: true }).check();
  await saveSettings(page, context);
  const saved = (await context.api("/v1/panel/settings/ai-moderation")).json;
  expect(jsonString(saved, "reportTranscription") === "REPORT_TRANSCRIPTION_MODE_ON_OPEN", "the transcription mode was not saved");
  expect(findInJson(jsonField(saved, "acknowledgements"), (entry) => jsonString(entry, "kind") === "PROCESSING_ACKNOWLEDGEMENT_KIND_REPORT_TRANSCRIPTION") !== null,
    "the report transcription acknowledgement was not recorded");
  await page.reload();
  await mode.click();
  await page.getByRole("option", { name: context.t("settings.tickets.voice.mode.off"), exact: true }).click();
  expect(await page.getByRole("checkbox", { name: context.t("settings.tickets.voice.acknowledge"), exact: true }).count() === 0,
    "the warning asks again after it was accepted");
  await saveSettings(page, context);
  const restored = (await context.api("/v1/panel/settings/ai-moderation")).json;
  expect(jsonString(restored, "reportTranscription") === "REPORT_TRANSCRIPTION_MODE_OFF", "report transcription was not switched off again");
}

const VOICE_TRANSCRIBE_ACTION: Flow = {
  name: "the voice clip of a report offers Transcribe for the reported player and for all tracks",
  async run(context) {
    await withTranscriptionStub(context, async () => voiceTranscribeAction(context));
  },
};

async function voiceTranscribeAction(context: FlowContext): Promise<void> {
  const id = await context.ticketIdWithSubject(`${EXAMPLE_PLAYER.name} is insulting players`);
  const page = await context.page(true);
  await context.open(page, `/panel/tickets/${encodeURIComponent(id)}`);
  await page.getByRole("button", { name: context.t("ticket.voice.listen"), exact: true }).click();
  const dialog = page.getByRole("dialog", { name: EXAMPLE_PLAYER.name });
  await visible(dialog.getByRole("slider", { name: context.t("voiceClip.player.position") }));
  const transcribe = dialog.getByRole("button", { name: context.t("voiceClip.transcribe.title"), exact: true });
  await visible(transcribe);
  await eventually(async () => transcribe.isEnabled(), "Transcribe stays disabled while a transcription provider is ready");
  await transcribe.click();
  await visible(page.getByRole("menuitem", { name: context.t("voiceClip.transcribe.target"), exact: true }));
  await visible(page.getByRole("menuitem", { name: context.t("voiceClip.transcribe.allTracks"), exact: true }));
  await page.keyboard.press("Escape");
}

type SettingsEdit =
  | { page: string; role: "textbox" | "spinbutton"; label: string; value: string }
  | { page: string; role: "switch" | "slider"; label: string }
  | { page: string; role: "dialog"; open: string; label: string; value: string; saveBar: boolean };

const SETTINGS_EDITS: readonly SettingsEdit[] = [
  { page: "profile", role: "textbox", label: "settings.panelDisplayName", value: "Flow Admin" },
  { page: "webhooks", role: "textbox", label: "settings.webhook.botName", value: "modl flow" },
  { page: "punishment-types", role: "dialog", open: "common.configure", label: "settings.page.staffDescription", value: "Flow staff description", saveBar: false },
  { page: "escalation", role: "slider", label: "settings.punishment.pointExpiry" },
  { page: "player-addresses", role: "spinbutton", label: "settings.playerAddresses.sharedLimitLabel", value: "12" },
  { page: "replays", role: "switch", label: "settings.replays.enabled" },
  { page: "voice-chat", role: "switch", label: "voice.mutes.enforce" },
  { page: "live-moderation", role: "spinbutton", label: "settings.live.outcomes.ticketsPerDay", value: "40" },
  { page: "forms", role: "switch", label: "settings.tickets.requireEmailForCreation" },
  { page: "labels", role: "dialog", open: "settings.tickets.editLabel", label: "settings.tickets.name", value: "Flow label", saveBar: true },
  { page: "quick-replies", role: "dialog", open: "settings.tickets.editCategory", label: "settings.tickets.categoryName", value: "Flow category", saveBar: true },
  { page: "ai-moderation", role: "textbox", label: "settings.ai.limits.callsPerHour", value: "50" },
  { page: "transcription", role: "textbox", label: "settings.transcription.limits.minutesPerHour", value: "45" },
  { page: "homepage", role: "textbox", label: "settings.homepage.tagline", value: "Flow tagline" },
  { page: "theme", role: "textbox", label: "settings.theme.primaryColor", value: "#1e88e5" },
  { page: "custom-css", role: "textbox", label: "settings.pages.customCss", value: ".flow{color:red}" },
  { page: "storage", role: "spinbutton", label: "settings.storage.limits.maxUploadMb.label", value: "90" },
  { page: "data-retention", role: "spinbutton", label: "settings.dataRetention.auditLog", value: "400" },
  { page: "updates", role: "switch", label: "settings.updates.prereleases" },
];

async function editInDialog(page: Page, context: FlowContext, edit: Extract<SettingsEdit, { role: "dialog" }>): Promise<Locator> {
  await page.getByRole("button", { name: context.t(edit.open), exact: true }).first().click();
  const dialog = page.getByRole("dialog");
  const field = dialog.getByRole("textbox", { name: context.t(edit.label), exact: true });
  await field.waitFor();
  return field;
}

async function sliderValue(field: Locator): Promise<string | null> {
  return field.getAttribute("aria-valuenow");
}

async function applyEdit(page: Page, context: FlowContext, edit: SettingsEdit, field: Locator): Promise<void> {
  switch (edit.role) {
    case "switch":
      await field.click();
      break;
    case "slider":
      await field.focus();
      await page.keyboard.press((await sliderValue(field)) === (await field.getAttribute("aria-valuemax")) ? "ArrowLeft" : "ArrowRight");
      break;
    case "textbox":
    case "spinbutton":
      await field.fill(edit.value);
      break;
    case "dialog":
      await field.fill(edit.value);
      await page.getByRole("dialog").getByRole("button", { name: context.t("common.save"), exact: true }).click();
      await page.getByRole("dialog").waitFor({ state: "hidden" });
      if (!edit.saveBar) return;
      break;
  }
  await saveSettings(page, context);
}

function settingsFlow(edit: SettingsEdit): Flow {
  return {
    name: `settings/${edit.page}: ${edit.label} saves and survives a reload`,
    async run(context) {
      const name = context.t(edit.label);
      const page = await context.page(true);
      await context.open(page, `/panel/settings/${edit.page}`);
      const field = edit.role === "dialog" ? await editInDialog(page, context, edit) : page.getByRole(edit.role, { name, exact: true }).first();
      await field.waitFor();
      const before = edit.role === "switch" ? await field.getAttribute("aria-checked") : edit.role === "slider" ? await sliderValue(field) : null;
      await applyEdit(page, context, edit, field);
      const changed = edit.role === "slider" ? await sliderValue(field) : null;
      await page.reload();
      switch (edit.role) {
        case "switch":
          await field.waitFor();
          expect((await field.getAttribute("aria-checked")) !== before, `${name} did not stay changed`);
          break;
        case "slider":
          await field.waitFor();
          expect(changed !== before && (await sliderValue(field)) === changed, `${name} reads ${String(await sliderValue(field))} after a reload, not ${String(changed)}`);
          break;
        case "textbox":
        case "spinbutton":
          await field.waitFor();
          expect((await field.inputValue()) === edit.value, `${name} reads "${await field.inputValue()}" after a reload`);
          break;
        case "dialog": {
          const reopened = await editInDialog(page, context, edit);
          expect((await reopened.inputValue()) === edit.value, `${name} reads "${await reopened.inputValue()}" after a reload`);
          break;
        }
      }
    },
  };
}

const CHAT_ABUSE = "6";
const AI_ANALYSIS_TIMEOUT_MS = 60_000;
const ANALYSIS_POLL_MS = 500;
const AI_SUGGESTED_PLAYER = seedPlayers().find((player) => player.name === "Creeperz");
const AI_MUTED_PLAYER = seedPlayers().find((player) => player.name === "FrostByte");
const AI_REPORTER = seedPlayers().find((player) => player.name === "LunaBuilds");

async function expectOk(context: FlowContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await context.api(path, method, json);
  if (result.status !== HttpStatus.ok) throw new Error(`${method} ${path} answered ${String(result.status)}: ${result.text.slice(0, 200)}`);
  return result;
}

async function setAiModeration(context: FlowContext, values: object): Promise<void> {
  const current = (await expectOk(context, "GET", AiEndpoints.moderation)).json;
  await expectOk(context, "PATCH", AiEndpoints.moderation, { ...values, expectedVersion: jsonField(current, "version") ?? 0 });
}

async function withAiModel(context: FlowContext, model: string, automated: boolean, run: () => Promise<void>): Promise<void> {
  const original = (await expectOk(context, "GET", AiEndpoints.moderation)).json;
  const activeProvider = jsonString((await expectOk(context, "GET", AiEndpoints.settings)).json, "activeProvider") ?? "";
  const stub = await AiStub.start(context.backend.project);
  try {
    await expectOk(context, "PUT", AiEndpoints.connection(AI_STUB_PROVIDER), stub.connection({ model }));
    await setAiModeration(context, {
      enableAIReview: true,
      enableAutomatedActions: automated,
      aiPunishmentConfigsUpdate: {
        configs: { [CHAT_ABUSE]: { id: CHAT_ABUSE, name: "Chat Abuse", aiDescription: "Spamming, profanity or abusive language", enabled: true } },
      },
    });
    await run();
  } finally {
    await setAiModeration(context, {
      enableAIReview: jsonField(original, "enableAIReview") === true,
      enableAutomatedActions: jsonField(original, "enableAutomatedActions") === true,
      aiPunishmentConfigsUpdate: { configs: jsonField(original, "aiPunishmentConfigs") ?? {} },
    });
    await context.api(AiEndpoints.connection(AI_STUB_PROVIDER), "DELETE");
    await context.api(AiEndpoints.settings, "PUT", { activeProvider });
    await AiStub.stop(context.backend.project);
  }
}

async function fileChatReport(context: FlowContext, target: { uuid: string; name: string }, line: string): Promise<string> {
  if (AI_REPORTER === undefined) throw new Error("the seed has no LunaBuilds");
  const created = await context.minecraft("/v1/minecraft/tickets", {
    creatorUuid: AI_REPORTER.uuid,
    creatorName: AI_REPORTER.name,
    type: "chat",
    subject: `Flow: ${target.name} insults players`,
    description: "Insulting people in global chat.",
    reportedPlayerUuid: target.uuid,
    reportedPlayerName: target.name,
    chatMessages: [`${AI_REPORTER.name}: good game everyone`, `${target.name}: ${line}`],
    priority: "normal",
    createdServer: "survival",
  });
  const id = jsonString(created, "id") ?? jsonString(created, "ticketId") ?? jsonString(jsonField(created, "data"), "id");
  if (id === null) throw new Error(`the report answered without an id: ${JSON.stringify(created).slice(0, 200)}`);
  return id;
}

async function analysisOf(context: FlowContext, ticketId: string, ready: (analysis: unknown) => boolean): Promise<unknown> {
  const deadline = Date.now() + AI_ANALYSIS_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const analysis = jsonField((await context.api(Endpoints.ticket(ticketId))).json, "aiAnalysis");
    if (ready(analysis)) return analysis;
    await sleep(ANALYSIS_POLL_MS);
  }
  throw new Error(`ticket ${ticketId} received no AI analysis`);
}

const APPLY_AI_SUGGESTION: Flow = {
  name: "apply an AI suggestion from a chat report",
  async run(context) {
    const target = AI_SUGGESTED_PLAYER;
    if (target === undefined) throw new Error("the seed has no Creeperz");
    const line = "you are all useless trash players";
    await withAiModel(context, "stub-low", false, async () => {
      const ticketId = await fileChatReport(context, target, line);
      await analysisOf(context, ticketId, (analysis) => jsonObject(analysis, "suggestedAction") !== null);
      const before = await context.playerText(target.uuid);
      const page = await context.page(true);
      await context.open(page, `/panel/tickets/${encodeURIComponent(ticketId)}`);
      await visible(page.getByTestId("ai-quote").filter({ hasText: line }));
      await page.getByRole("button", { name: context.t("ticket.ai.apply"), exact: true }).click();
      await visible(page.locator("li", { hasText: context.t("ticket.aiApplied") }));
      await eventually(async () => (await context.playerText(target.uuid)).length > before.length, "the suggested punishment was not added to the reported player");
      const applied = jsonField((await context.api(Endpoints.ticket(ticketId))).json, "aiAnalysis");
      expect(jsonString(applied, "appliedBy") !== null, "the analysis does not record who applied it");
      await visible(page.getByText(context.t("ticket.ai.appliedByStaff")));
    });
  },
};

const CONFIRM_AUTOMATED_MUTE: Flow = {
  name: "confirm an automated mute from the player window",
  async run(context) {
    const target = AI_MUTED_PLAYER;
    if (target === undefined) throw new Error("the seed has no FrostByte");
    await withAiModel(context, "stub-violation", true, async () => {
      const ticketId = await fileChatReport(context, target, "nobody wants you here, quit the server");
      const analysis = await analysisOf(context, ticketId, (candidate) => jsonField(candidate, "wasAppliedAutomatically") === true);
      const punishmentId = jsonString(analysis, "punishmentId");
      if (punishmentId === null) throw new Error("the automated analysis names no punishment");
      const awaiting = async () => jsonField((await context.api(AiEndpoints.punishment(punishmentId))).json, "awaitingConfirmation") === true;
      expect(await awaiting(), "the automated mute does not await confirmation");
      const page = await context.page(true);
      await context.open(page, `/panel?player=${target.uuid}`);
      const window = page.getByRole("dialog", { name: target.name });
      await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
      const entry = window.locator("div.rounded-lg.border", { hasText: punishmentId }).first();
      await entry.getByRole("button", { name: context.t("common.showMore") }).click();
      await entry.getByRole("button", { name: context.t("ticket.ai.confirm"), exact: true }).click();
      await visible(page.locator("li", { hasText: context.t("ticket.aiConfirmed") }));
      await eventually(async () => jsonField((await context.api(AiEndpoints.punishment(punishmentId))).json, "automatedConfirmed") === true, "the automated mute is not confirmed");
      expect(!(await awaiting()), "the confirmed mute still awaits confirmation");
      await entry.getByRole("button", { name: context.t("ticket.ai.confirm"), exact: true }).waitFor({ state: "detached" });
    });
  },
};

async function decideAutomodEpisode(context: FlowContext, player: AutomodSuspect, button: string, decision: string, label: string): Promise<unknown> {
  const ticketId = await context.ticketIdWithSubject(AUTOMOD_SUBJECT(player.name));
  const page = await context.page(true);
  await context.open(page, `/panel/tickets/${encodeURIComponent(ticketId)}`);
  const episode = page.getByTestId("automod-episode").first();
  await visible(episode.getByText(player.line));
  await episode.getByRole("button", { name: context.t(button), exact: true }).click();
  const recorded = async () => jsonArray((await context.api(LiveEndpoints.episodes(ticketId))).json, "episodes")[0];
  await eventually(async () => jsonString(await recorded(), "decision") === decision, `the episode of ${player.name} was not decided`);
  await visible(episode.getByText(context.t(label)));
  await episode.getByRole("button", { name: context.t(button), exact: true }).waitFor({ state: "detached" });
  return recorded();
}

const DECIDE_AUTOMOD_EPISODES: Flow = {
  name: "apply one automod episode and dismiss another",
  async run(context) {
    const applied = await decideAutomodEpisode(context, APPLIED_SUSPECT, "ticket.automod.apply", AutomodDecisions.agreed, "ticket.automod.agreed");
    const punishmentId = jsonString(applied, "punishmentId");
    expect(punishmentId !== null && (await context.playerText(APPLIED_SUSPECT.uuid)).includes(punishmentId), "the applied episode punished nobody");
    const dismissed = await decideAutomodEpisode(context, DISMISSED_SUSPECT, "ticket.automod.dismiss", AutomodDecisions.disagreed, "ticket.automod.disagreed");
    expect(jsonString(dismissed, "punishmentId") === null, "the dismissed episode names a punishment");
  },
};

export const FLOWS: readonly Flow[] = [SIGN_IN, PLAYER_WINDOW, PUNISH, PUNISH_WITHOUT_REASON, TICKET_REPLY, TICKET_ACCESSIBLE_NAMES, LINKED_TICKETS, VOICE_EVIDENCE, VOICE_LABEL, VOICE_SHARE, REPLAY_SHARE, ACCEPT_REPORT, APPLY_AI_SUGGESTION, CONFIRM_AUTOMATED_MUTE, DECIDE_AUTOMOD_EPISODES, APPEAL, PARDON_APPEAL, PUBLIC_PAGES_ON_A_PHONE, INVITE, ROLLBACK_FROM_STAFF_DETAILS, MAIL_REFUSED, DRAFT_ACROSS_LAYOUTS, SOURCE_LINK_IN_NAVIGATION, SETTINGS_ON_A_TABLET, PASSWORD_SIGN_IN_NEEDS_OWNER_PASSWORD, ARTICLE_IMAGE, HOMEPAGE_OFF, KEYBOARD_FOCUS, TRANSCRIPTION_TRAINING_PROVIDER, VOICE_REPORTS_SETTINGS, VOICE_TRANSCRIBE_ACTION, ...SETTINGS_EDITS.map(settingsFlow)];

export function selectedFlows(only: string | null): readonly Flow[] {
  const selected = FLOWS.filter((flow) => only === null || flow.name.includes(only));
  if (selected.length === 0) throw new Error(`no flow name contains "${only ?? ""}"`);
  return selected;
}

function fileSafe(name: string): string {
  return name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 60);
}

export interface FlowPanel {
  backend: ShotsBackend;
  owner: SessionCredentials;
  outDir: string;
  logger: Logger;
}

async function runFlow(flow: Flow, panel: FlowPanel, browser: ShotBrowser): Promise<FlowResult> {
  const context = new FlowContext(panel.backend, browser, panel.owner);
  const started = Date.now();
  const ended = () => ({ name: flow.name, panel: panel.backend.name, seconds: Math.round((Date.now() - started) / 1000) });
  try {
    await panel.backend.skipRateLimitWindow();
    await flow.run(context);
    panel.logger.info(`passed: ${flow.name}`);
    return { ...ended(), ok: true };
  } catch (error) {
    const reason = errorMessage(error).split("\n")[0] ?? "";
    panel.logger.warn(`FAILED: ${flow.name}: ${reason}`);
    const page = context.pages.at(-1);
    const screenshot = join(panel.outDir, `${fileSafe(flow.name)}.${panel.backend.name}.png`);
    const pictured = await page?.screenshot({ path: screenshot }).then(() => true, () => false) ?? false;
    return { ...ended(), ok: false, error: reason, ...(pictured ? { screenshot } : {}) };
  } finally {
    await Promise.allSettled(context.pages.map(async (page) => page.context().close()));
  }
}

export async function runWaitingFlows(waiting: Flow[], panel: FlowPanel, results: FlowResult[]): Promise<void> {
  const browser = await ShotBrowser.open(panel.backend);
  try {
    for (let flow = waiting.shift(); flow !== undefined; flow = waiting.shift()) {
      results.push(await runFlow(flow, panel, browser));
      throwIfCancelled();
    }
  } finally {
    await browser.close();
  }
}

export function writeFlowReport(run: FlowRun, outDir: string): void {
  writeJson(join(outDir, "flows.json"), run);
  writeText(join(outDir, "flows.md"), flowReport(run, (path) => path.slice(outDir.length + 1)));
}
