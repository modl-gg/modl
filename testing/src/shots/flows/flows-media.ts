import { readFileSync } from "node:fs";
import { join } from "node:path";
import type { Locator, Page } from "playwright-core";
import { Endpoints } from "../../lib/contract/contract";
import { HttpStatus, jsonObject, jsonString } from "../../lib/panel/http";
import { REPO_ROOT } from "../../lib/paths";
import { EXAMPLE_PLAYER } from "../../seed/dataset";
import { VIRTUAL_NOW } from "../dataset";
import { withTranscriptionStub } from "./flow-ai";
import { publicStatus, reportedClipId } from "./flow-api";
import { eventually, expect, failRequests, INSULT_REPORT, responseDuring, staysVisible, visible, type Flow, type FlowContext } from "./flow-context";
import { hasInJson } from "../json";
import { serveEmptyClientJar } from "./replay-assets";

const REPLAY_FIXTURE = join(REPO_ROOT, "libs", "replay-format", "src", "test", "resources", "fixtures", "v5", "latest.modlreplay");
const REPLAY_VERSION = "26.1.2";
const REPLAY_OPEN_TIMEOUT_MS = 45_000;
const PAST_THE_STALE_TIME_MS = 60_000;
const SHARE_TOKEN = /\/(?:replay|voice)\/([A-Za-z0-9_-]+)$/;
const SHARE_DIALOG_CHUNK = /\/assets\/MediaShareDialog-[^/]+\.js$/;
const LABEL_PANEL_CHUNK = /\/assets\/LabelPanel-[^/]+\.js$/;

function clipPosition(context: FlowContext, within: Page | Locator): Locator {
  return within.getByRole("slider", { name: context.t("voiceClip.player.position") });
}

async function seededClipId(context: FlowContext): Promise<string> {
  return reportedClipId(context, await context.ticketIdWithSubject(INSULT_REPORT));
}

export const VOICE_EVIDENCE: Flow = {
  name: "listen to the voice clip of a report and see the access recorded",
  async run(context) {
    const clipId = await seededClipId(context);
    const dialog = await context.openReportedClip(await context.page(true));
    await visible(clipPosition(context, dialog));
    await visible(dialog.getByText(context.t("voiceClip.provenance.reasons.report"), { exact: true }));
    await eventually(async () => {
      const access = (await context.api(`${Endpoints.voiceClip(clipId)}/access`)).json;
      return hasInJson(access, (candidate) => jsonString(candidate, "access") === "MEDIA_ACCESS_KIND_PLAY");
    }, "opening the voice clip recorded no play access");
  },
};

export const VOICE_TRANSCRIPT_RETRY: Flow = {
  name: "a voice clip whose transcript fails to load says so and recovers",
  async run(context) {
    const transcript = `${Endpoints.voiceClip(await seededClipId(context))}/transcript`;
    const page = await context.page(true);
    const restore = await failRequests(page, transcript, 503);
    const dialog = await context.openReportedClip(page);
    await visible(clipPosition(context, dialog));
    const failure = dialog.getByRole("alert").filter({ hasText: context.t("voiceClip.transcript.loadFailed") });
    await visible(failure);
    await restore();
    await responseDuring(page, transcript, async () => dialog.getByRole("button", { name: context.t("common.retry"), exact: true }).click());
    await failure.waitFor({ state: "hidden" });
  },
};

export const VOICE_LABEL: Flow = {
  name: "label the reported player's voice track and see the label stored",
  async run(context) {
    const clipId = await seededClipId(context);
    const dialog = await context.openReportedClip(await context.page(true));
    const verdict = dialog.getByRole("radiogroup", { name: context.t("voiceClip.labels.verdict", { name: EXAMPLE_PLAYER.name }), exact: true });
    await verdict.getByRole("radio", { name: context.t("voiceClip.labels.verdicts.abusive"), exact: true }).click();
    await dialog.getByRole("textbox", { name: context.t("voiceClip.labels.notesFor", { name: EXAMPLE_PLAYER.name }), exact: true }).fill("Flow label");
    await dialog.getByRole("button", { name: context.t("voiceClip.labels.save"), exact: true }).click();
    await eventually(async () => {
      const clip = (await context.api(Endpoints.voiceClip(clipId))).json;
      return hasInJson(clip, (candidate) => jsonString(candidate, "verdict") === "VOICE_CLIP_VERDICT_ABUSIVE" && jsonString(candidate, "notes") === "Flow label");
    }, "saving the voice label stored nothing");
  },
};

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

export const VOICE_SHARE: Flow = {
  name: "share a voice clip, play it logged out, and revoke the link",
  async run(context) {
    const page = await context.page(true);
    await context.openReportedClip(page);
    const token = await createShareLink(page, context, "media.share.title.voice");
    const path = `/v1/public/voice-clips/shared/${encodeURIComponent(token)}`;
    expect((await publicStatus(context, path)).status === HttpStatus.ok, "the new voice share is not served");
    const visitor = await context.page(false);
    await context.open(visitor, `/voice/${encodeURIComponent(token)}`);
    await visible(clipPosition(context, visitor));
    await revokeShareLink(page, context, "media.share.title.voice");
    await expectShareGone(context, path, "VOICE_SHARE_NOT_FOUND");
    await visitor.reload();
    await visible(visitor.getByText(context.t("media.share.unavailable"), { exact: true }));
  },
};

export const SHARE_DIALOG_NOT_LOADED: Flow = {
  name: "a share dialog that cannot load leaves the voice clip open",
  async run(context) {
    const page = await context.page(true);
    await page.route(SHARE_DIALOG_CHUNK, async (route) => route.abort());
    const dialog = await context.openReportedClip(page);
    const share = dialog.getByRole("button", { name: context.t("media.share.title.voice"), exact: true });
    await visible(clipPosition(context, dialog));
    await Promise.all([page.waitForEvent("load"), share.click()]);
    await visible(clipPosition(context, dialog));
    await share.click();
    await visible(page.getByText(context.t("pages.routeLoadFailed"), { exact: true }));
    await visible(clipPosition(context, dialog));
    await visible(page.getByText(INSULT_REPORT));
  },
};

export const VOICE_TRANSCRIBE_ACTION: Flow = {
  name: "the voice clip of a report offers Transcribe for the reported player and for all tracks",
  async run(context) {
    await withTranscriptionStub(context, async () => {
      const page = await context.page(true);
      const dialog = await context.openReportedClip(page);
      await visible(clipPosition(context, dialog));
      const transcribe = dialog.getByRole("button", { name: context.t("voiceClip.transcribe.title"), exact: true });
      await visible(transcribe);
      await eventually(async () => transcribe.isEnabled(), "Transcribe stays disabled while a transcription provider is ready");
      await transcribe.click();
      await visible(page.getByRole("menuitem", { name: context.t("voiceClip.transcribe.target"), exact: true }));
      await visible(page.getByRole("menuitem", { name: context.t("voiceClip.transcribe.allTracks"), exact: true }));
      await page.keyboard.press("Escape");
    });
  },
};

async function uploadReplay(context: FlowContext): Promise<string> {
  const bytes = readFileSync(REPLAY_FIXTURE);
  const init = await context.minecraft("/v1/minecraft/replays/upload", {
    mcVersion: REPLAY_VERSION, fileSize: bytes.length, targetUuid: EXAMPLE_PLAYER.uuid, targetName: EXAMPLE_PLAYER.name,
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

export const REPLAY_SHARE: Flow = {
  name: "share a replay, load it logged out, and revoke the link",
  async run(context) {
    const replayId = await uploadReplay(context);
    const page = await context.page(true);
    await context.open(page, `/panel?replay=${encodeURIComponent(replayId)}`);
    const token = await createShareLink(page, context, "media.share.title.replay");
    const file = Endpoints.sharedReplayFile(token);
    expect((await publicStatus(context, Endpoints.sharedReplay(token))).status === HttpStatus.ok, "the new replay share is not served");
    const visitor = await context.page(false);
    await context.open(visitor, `/replay/${encodeURIComponent(token)}`);
    await visible(visitor.getByRole("heading", { name: EXAMPLE_PLAYER.name, exact: true }));
    await visible(visitor.getByText(context.t("replayViewer.failure.assetsUnreachable"), { exact: true }));
    expect((await publicStatus(context, file)).status === HttpStatus.ok, "the logged-out visitor cannot load the shared replay file");
    await revokeShareLink(page, context, "media.share.title.replay");
    await expectShareGone(context, Endpoints.sharedReplay(token), "REPLAY_SHARE_NOT_FOUND");
    await expectShareGone(context, file, "REPLAY_SHARE_NOT_FOUND");
    await visitor.reload();
    await visible(visitor.getByText(context.t("media.share.unavailable"), { exact: true }));
  },
};

export const PLAYER_REPLAYS_RETRY: Flow = {
  name: "the Replays tab of a player recovers from a failed request and keeps its list through a failed refresh",
  async run(context) {
    const path = `/v1/panel/players/${EXAMPLE_PLAYER.uuid}/replays`;
    await uploadReplay(context);
    const page = await context.page(true);
    const restore = await failRequests(page, path, 500);
    const window = await context.openPlayerWindow(page, EXAMPLE_PLAYER);
    await window.getByRole("tab", { name: context.t("player.tabs.replays"), exact: true }).click();
    const tab = window.getByRole("tabpanel", { name: context.t("player.tabs.replays"), exact: true });
    const retry = tab.getByRole("alert").getByRole("button", { name: context.t("common.retry"), exact: true });
    await visible(retry);
    await restore();
    await retry.click();
    const openReplay = tab.getByRole("button", { name: context.t("player.openReplay"), exact: true });
    await visible(openReplay);
    await failRequests(page, path, 400);
    await page.clock.setFixedTime(VIRTUAL_NOW + PAST_THE_STALE_TIME_MS);
    await responseDuring(page, path, async () => page.locator("body").dispatchEvent("visibilitychange"));
    await staysVisible(openReplay, "a failed refresh removed the loaded replays");
  },
};

export const REPLAY_LABELS_NOT_LOADED: Flow = {
  name: "a label panel that cannot load leaves the replay open",
  async run(context) {
    const replayId = await uploadReplay(context);
    const page = await context.page(true);
    await serveEmptyClientJar(page, REPLAY_VERSION);
    await page.route(LABEL_PANEL_CHUNK, async (route) => route.abort());
    await context.open(page, `/panel?replay=${encodeURIComponent(replayId)}`);
    const labels = page.getByRole("button", { name: context.t("replayViewer.labels.title"), exact: true });
    const viewer = page.getByRole("dialog").filter({ has: labels });
    const controls = viewer.getByRole("button", { name: context.t("replayViewer.players"), exact: true });
    await controls.waitFor({ timeout: REPLAY_OPEN_TIMEOUT_MS });
    await Promise.all([page.waitForEvent("load"), labels.click()]);
    await controls.waitFor({ timeout: REPLAY_OPEN_TIMEOUT_MS });
    await labels.click();
    await visible(page.getByText(context.t("pages.routeLoadFailed"), { exact: true }));
    await staysVisible(controls, "a label panel that did not load closed the replay");
  },
};

export const REPLAY_LABELS: Flow = {
  name: "leaving a replay with unsaved labels asks first and stays on the page",
  async run(context) {
    const text = "Flow: steady aim";
    await uploadReplay(context);
    const page = await context.page(true);
    await serveEmptyClientJar(page, REPLAY_VERSION);
    const window = await context.openPlayerWindow(page, EXAMPLE_PLAYER);
    await window.getByRole("tab", { name: context.t("player.tabs.replays"), exact: true }).click();
    await window.getByRole("button", { name: context.t("player.openReplay"), exact: true }).first().click();
    const labels = context.t("replayViewer.labels.title");
    const viewer = page.getByRole("dialog").filter({ has: page.getByRole("button", { name: labels, exact: true }) });
    await viewer.getByRole("button", { name: labels, exact: true }).click();
    const legit = viewer.getByRole("complementary", { name: labels }).getByRole("button", { name: context.t("replayViewer.labels.verdict.legit"), exact: true }).first();
    await legit.waitFor({ timeout: REPLAY_OPEN_TIMEOUT_MS });
    await legit.click();
    const notes = viewer.getByRole("textbox", { name: context.t("replayViewer.labels.notes"), exact: true });
    await notes.fill(text);
    const confirmation = page.getByRole("alertdialog", { name: context.t("replayViewer.labels.discardTitle") });
    await page.goBack();
    await confirmation.getByRole("button", { name: context.t("common.cancel"), exact: true }).click();
    await confirmation.waitFor({ state: "hidden" });
    expect((await notes.inputValue()) === text, `the label notes read "${await notes.inputValue()}" after Cancel`);
    await page.goBack();
    await confirmation.getByRole("button", { name: context.t("replayViewer.labels.discard"), exact: true }).click();
    await viewer.waitFor({ state: "hidden" });
    await visible(window);
    const left = new URL(page.url());
    expect(left.pathname === "/panel" && !left.searchParams.has("replay"), `discarding the labels left the page for ${page.url()}`);
  },
};
