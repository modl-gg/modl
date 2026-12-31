import type { Locator, Page } from "playwright-core";
import { AiEndpoints } from "../../lib/ai/ai-contract";
import { CHAT_ABUSE_ORDINAL } from "../../lib/ai/ai-moderation-settings";
import { Endpoints } from "../../lib/contract/contract";
import { EXAMPLE_PLAYER } from "../../seed/dataset";
import { expectOk } from "./flow-api";
import { attachFile, choosePunishmentType, delayRequests, eventually, expect, failRequests, INSULT_REPORT, ONE_PIXEL_PNG, requestDuring, seedPlayer, staysVisible, visible, type Flow, type FlowContext } from "./flow-context";

const UPLOAD_PLAYER = seedPlayer("LapisLad");
const RENAMED_TYPE_PLAYER = seedPlayer("JungleJim");
const FIRST_VOICE_PLAYER = seedPlayer("HoneyBee_");
const SECOND_VOICE_PLAYER = seedPlayer("GlowSquidd");
const MEDIA_CONFIRM = "/v1/panel/media/confirm";
const UNKNOWN_PUNISHMENT = "UNKNOWN1";
const UNREACHED_PUNISHMENT = "UNKNOWN2";

async function openPunishTab(context: FlowContext, page: Page, player: { uuid: string; name: string }): Promise<Locator> {
  const window = await context.openPlayerWindow(page, player);
  await window.getByRole("tab", { name: context.t("player.tabs.punish") }).click();
  return window;
}

function applyButton(window: Locator): Locator {
  return window.getByRole("button", { name: /^(Mute|Ban) for / });
}

function severity(context: FlowContext, window: Locator, labelKey: string): Locator {
  return window.getByRole("radiogroup", { name: context.t("punishment.severity") }).getByRole("radio", { name: context.t(labelKey), exact: true });
}

export const PLAYER_WINDOW: Flow = {
  name: "a player window shows the punishment history",
  async run(context) {
    const window = await context.openPlayerWindow(await context.page(true), EXAMPLE_PLAYER);
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    await visible(window.getByText("Toxic behaviour toward other players"));
  },
};

export const PUNISH: Flow = {
  name: "punish a player from the player window, which keeps its form through Escape and Minimize",
  async run(context) {
    const text = "Flow: muted from the player window";
    const page = await context.page(true);
    const window = await openPunishTab(context, page, EXAMPLE_PLAYER);
    await choosePunishmentType(context, window, "Manual Mute");
    await window.getByRole("spinbutton", { name: context.t("punishment.duration") }).fill("2");
    await window.getByRole("button", { name: context.t("punishment.moreOptions") }).click();
    const reason = window.getByRole("textbox", { name: context.t("punishment.reason") });
    await reason.fill(text);
    await reason.press("Escape");
    await visible(window);
    expect((await reason.inputValue()) === text, `the reason reads "${await reason.inputValue()}" after Escape`);
    await window.getByRole("button", { name: context.t("common.minimize"), exact: true }).click();
    await reason.waitFor({ state: "hidden" });
    await page.getByRole("dialog", { name: EXAMPLE_PLAYER.name, exact: true }).getByRole("button", { name: context.t("common.restore"), exact: true }).click();
    await visible(reason);
    expect((await window.getByRole("tab", { name: context.t("player.tabs.punish") }).getAttribute("aria-selected")) === "true", "the restored window left the Punish tab");
    expect((await reason.inputValue()) === text, `the reason reads "${await reason.inputValue()}" after Minimize and Restore`);
    await applyButton(window).click();
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    await visible(window.getByText(text));
    await eventually(async () => (await context.playerText(EXAMPLE_PLAYER.uuid)).includes(text), "the new mute is not on the player");
  },
};

export const PUNISH_WITHOUT_REASON: Flow = {
  name: "ban a player without a reason and keep the staff note",
  async run(context) {
    const note = "Flow: banned without a reason";
    const window = await openPunishTab(context, await context.page(true), EXAMPLE_PLAYER);
    await choosePunishmentType(context, window, "Manual Ban");
    await window.getByRole("spinbutton", { name: context.t("punishment.duration") }).fill("1");
    await window.getByRole("button", { name: context.t("punishment.moreOptions") }).click();
    await window.getByRole("textbox", { name: context.t("punishment.staffNotes") }).fill(note);
    await applyButton(window).click();
    await eventually(async () => (await context.playerText(EXAMPLE_PLAYER.uuid)).includes(note), "the new ban is not on the player");
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    const entry = window.locator("div.rounded-lg.border", { hasText: "Manual Ban" }).first();
    await entry.getByRole("button", { name: context.t("common.showMore") }).click();
    await visible(entry.getByText(note));
  },
};

export const PUNISH_DURING_UPLOAD: Flow = {
  name: "edit the punishment form while its evidence uploads and keep every change",
  async run(context) {
    const note = "Flow: written during the upload";
    const evidence = "flow-evidence.png";
    const page = await context.page(true);
    const window = await openPunishTab(context, page, UPLOAD_PLAYER);
    await choosePunishmentType(context, window, "Chat Abuse");
    await severity(context, window, "punishment.severityRegular").click();
    await window.getByRole("button", { name: context.t("punishment.moreOptions") }).click();
    await window.getByRole("button", { name: context.t("player.addEvidence"), exact: true }).click();
    const release = await delayRequests(page, MEDIA_CONFIRM);
    await requestDuring(page, MEDIA_CONFIRM, async () => attachFile(
      window.getByRole("button", { name: context.t("upload.attachFiles"), exact: true }),
      { name: evidence, mimeType: "image/png", buffer: ONE_PIXEL_PNG },
    ));
    const notes = window.getByRole("textbox", { name: context.t("punishment.staffNotes") });
    await notes.fill(note);
    const aggravated = severity(context, window, "punishment.severityAggravated");
    await aggravated.click();
    expect(await applyButton(window).isDisabled(), "Apply is enabled while the evidence uploads");
    release();
    await visible(window.getByText(evidence, { exact: true }));
    expect((await notes.inputValue()) === note, `the staff notes read "${await notes.inputValue()}" after the upload`);
    expect((await aggravated.getAttribute("aria-checked")) === "true", "the upload changed the severity back");
    await eventually(async () => applyButton(window).isEnabled(), "Apply stays disabled after the upload");
    await applyButton(window).click();
    await eventually(async () => {
      const player = await context.playerText(UPLOAD_PLAYER.uuid);
      return player.includes(note) && player.includes(evidence);
    }, "the punishment with its note and evidence is not on the player");
  },
};

export const PUNISH_WITH_A_RENAMED_TYPE: Flow = {
  name: "a punishment type renamed while its form is open keeps the form",
  async run(context) {
    const renamed = "Flow Chat Abuse";
    const note = "Flow: the type was renamed";
    const type = Endpoints.punishmentType(CHAT_ABUSE_ORDINAL);
    const window = await openPunishTab(context, await context.page(true), RENAMED_TYPE_PLAYER);
    await choosePunishmentType(context, window, "Chat Abuse");
    await severity(context, window, "punishment.severityLenient").click();
    await window.getByRole("button", { name: context.t("punishment.moreOptions") }).click();
    const notes = window.getByRole("textbox", { name: context.t("punishment.staffNotes") });
    await notes.fill(note);
    try {
      await expectOk(context, "PATCH", type, { name: renamed });
      await visible(window.getByRole("combobox", { name: context.t("punishment.type"), exact: true }).getByText(renamed, { exact: true }));
      expect((await notes.inputValue()) === note, `the staff notes read "${await notes.inputValue()}" after the rename`);
      await applyButton(window).click();
      await eventually(async () => (await context.playerText(RENAMED_TYPE_PLAYER.uuid)).includes(note), "the punishment of the renamed type is not on the player");
    } finally {
      await expectOk(context, "PATCH", type, { name: "Chat Abuse" });
    }
  },
};

async function openLookup(context: FlowContext, page: Page, query: string): Promise<void> {
  await page.getByRole("button", { name: context.t("nav.lookup"), exact: true }).click();
  await page.getByRole("textbox", { name: context.t("search.searchPlayers"), exact: true }).fill(query);
}

export const PUNISHMENT_LOOKUP: Flow = {
  name: "a punishment lookup tells an unknown id from a failed request",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel");
    await openLookup(context, page, `#${UNKNOWN_PUNISHMENT}`);
    await visible(page.getByText(context.t("search.punishmentNotFound", { id: UNKNOWN_PUNISHMENT })));
    const restore = await failRequests(page, AiEndpoints.punishment(UNREACHED_PUNISHMENT), 503);
    await page.getByRole("textbox", { name: context.t("search.searchPlayers"), exact: true }).fill(`#${UNREACHED_PUNISHMENT}`);
    const failure = page.getByRole("alert").filter({ hasText: context.t("search.failed") });
    await visible(failure);
    await restore();
    await failure.getByRole("button", { name: context.t("common.retry"), exact: true }).click();
    await visible(page.getByText(context.t("search.punishmentNotFound", { id: UNREACHED_PUNISHMENT })));
  },
};

export const VOICE_EXEMPTION_OF_TWO_WINDOWS: Flow = {
  name: "the voice exemption of the second player window names the second player",
  async run(context) {
    const page = await context.page(true);
    const first = await context.openPlayerWindow(page, FIRST_VOICE_PLAYER);
    await first.getByRole("tab", { name: context.t("player.tabs.voice"), exact: true }).click();
    await visible(first.getByText(context.t("voiceClip.data.exempt"), { exact: true }));
    await openLookup(context, page, SECOND_VOICE_PLAYER.name);
    await page.getByRole("button", { name: SECOND_VOICE_PLAYER.name }).first().click();
    const second = page.getByRole("dialog", { name: SECOND_VOICE_PLAYER.name, exact: true });
    await second.getByRole("tab", { name: context.t("player.tabs.voice"), exact: true }).click();
    await eventually(async () => second.getByRole("switch", { name: context.t("voiceClip.data.exempt"), exact: true }).isEnabled(), "the exemption of the second player did not load");
    await second.getByText(context.t("voiceClip.data.exempt"), { exact: true }).click();
    const title = context.t("voiceClip.data.dialogTitle", { action: context.t("voiceClip.data.exempt"), player: SECOND_VOICE_PLAYER.name });
    const reason = page.getByRole("dialog", { name: title, exact: true });
    await visible(reason);
    await reason.getByRole("button", { name: context.t("common.cancel"), exact: true }).click();
    await reason.waitFor({ state: "hidden" });
  },
};

export const VOICE_EXPORT_KEEPS_ITS_DIALOG: Flow = {
  name: "the voice data dialog stays open until the export it started is done",
  async run(context) {
    const path = `/v1/panel/players/${EXAMPLE_PLAYER.uuid}/voice-data/export`;
    const page = await context.page(true);
    const window = await context.openPlayerWindow(page, EXAMPLE_PLAYER);
    await window.getByRole("tab", { name: context.t("player.tabs.voice"), exact: true }).click();
    const action = context.t("voiceClip.data.export");
    await window.getByRole("button", { name: action, exact: true }).click();
    const dialog = page.getByRole("dialog", { name: context.t("voiceClip.data.dialogTitle", { action, player: EXAMPLE_PLAYER.name }), exact: true });
    const reason = dialog.getByRole("textbox", { name: context.t("voiceClip.reason"), exact: true });
    await reason.fill("Flow: data request");
    const release = await delayRequests(page, path);
    await requestDuring(page, path, async () => dialog.getByRole("button", { name: action, exact: true }).click());
    await eventually(async () => dialog.getByRole("button", { name: context.t("common.cancel"), exact: true }).isDisabled(), "Cancel is enabled while the export runs");
    await reason.press("Escape");
    await staysVisible(dialog, "Escape closed the dialog of a running export");
    release();
    await dialog.waitFor({ state: "hidden" });
  },
};

export const PLAYER_TICKETS_RETRY: Flow = {
  name: "the Tickets tab of a player recovers from a failed request",
  async run(context) {
    const page = await context.page(true);
    const restore = await failRequests(page, `/v1/panel/tickets/player/${EXAMPLE_PLAYER.uuid}`, 500);
    const window = await context.openPlayerWindow(page, EXAMPLE_PLAYER);
    await window.getByRole("tab", { name: context.t("player.tabs.tickets"), exact: true }).click();
    const retry = window.getByRole("tabpanel", { name: context.t("player.tabs.tickets"), exact: true }).getByRole("alert").getByRole("button", { name: context.t("common.retry"), exact: true });
    await visible(retry);
    await restore();
    await retry.click();
    await visible(window.getByRole("button", { name: INSULT_REPORT }));
  },
};
