import type { Locator, Page } from "playwright-core";
import { AiEndpoints } from "../../lib/ai/ai-contract";
import { Endpoints } from "../../lib/contract/contract";
import { HttpStatus, jsonField, jsonString } from "../../lib/panel/http";
import { localeLookup } from "../../lib/panel/panel-locale";
import { MOBILE } from "../capture";
import { TRANSCRIPTION_SETTINGS, withTranscriptionStub } from "./flow-ai";
import { expectOk, settingsVersion } from "./flow-api";
import { eventually, expect, failRequests, holdsFocus, requestDuring, rewriteAnswers, saveSettings, visible, type Flow, type FlowContext } from "./flow-context";
import { hasInJson, JSON_OBJECT } from "../json";

const OUTSIDE_THE_DIALOG = { x: 5, y: 5 } as const;
const EDITED_TYPE = "/panel/settings/punishment-types/6";

export const MAIL_REFUSED: Flow = {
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

export const DRAFT_ACROSS_LAYOUTS: Flow = {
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

export const SOURCE_LINK_IN_SETTINGS: Flow = {
  name: "settings: the source code link is shown in Settings on desktop, and not on phones",
  async run(context) {
    const page = await context.page(true);
    const link = page.getByRole("link", { name: context.t("footer.sourceCodeLink"), exact: true });
    await context.open(page, "/panel/settings");
    await visible(link);
    await page.setViewportSize(MOBILE);
    await visible(page.locator('nav a[href="/panel/tickets"]'));
    await link.waitFor({ state: "detached" });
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

export const SETTINGS_ON_A_TABLET: Flow = {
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

export const PASSWORD_SIGN_IN_NEEDS_OWNER_PASSWORD: Flow = {
  name: "settings/sign-in: Password cannot be saved while the owner has no password",
  async run(context) {
    const security = await context.api("/v1/panel/auth/security");
    expect(security.status === HttpStatus.ok, `the account security answered ${String(security.status)}`);
    expect(jsonField(security.json, "hasPassword") !== true, "the seeded owner already has a password");
    const page = await context.page(true);
    await context.open(page, "/panel/settings/sign-in");
    await page.getByRole("combobox", { name: context.t("settings.signIn.title"), exact: true }).click();
    await page.getByRole("option", { name: context.t("settings.signIn.password"), exact: true }).click();
    await visible(page.getByText(context.t("settings.signIn.ownerPasswordRequired"), { exact: true }));
    const save = page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true });
    await visible(save);
    expect(await save.isDisabled(), "Save is enabled for Password while the owner has no password");
  },
};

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

export const KEYBOARD_FOCUS: Flow = {
  name: "keyboard focus returns to the control that opened a dialog or a player window",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/settings/roles");
    const createRole = page.getByRole("button", { name: context.t("settings.roles.createRole"), exact: true });
    await returnsFocusAfterEscape(page, createRole, page.getByRole("dialog"), "the new role dialog");
    const deleteRole = page.getByRole("button", { name: context.t("settings.roles.deleteRole"), exact: true, disabled: false }).first();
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

export const TRANSCRIPTION_TRAINING_PROVIDER: Flow = {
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
    const settings = (await context.api(TRANSCRIPTION_SETTINGS)).json;
    expect(jsonString(settings, "activeProvider") === "mistral", "Mistral is not the active transcription provider after one save");
    expect(hasInJson(jsonField(settings, "acknowledgements"), (entry) => jsonString(entry, "subject") === "mistral"),
      "the training acknowledgement was not recorded for Mistral");
    await page.reload();
    await page.getByRole("combobox", { name: context.t("settings.ai.provider"), exact: true }).waitFor();
    expect(await page.getByRole("checkbox", { name: context.t("settings.ai.acknowledge"), exact: true }).count() === 0,
      "the training warning asks again after it was accepted for Mistral");
  },
};

async function voiceReportsSettings(context: FlowContext): Promise<void> {
  const before = (await context.api(AiEndpoints.moderation)).json;
  expect(jsonField(before, "transcriptionReady") === true, "no transcription provider is ready for the voice reports section");
  const page = await context.page(true);
  await context.open(page, "/panel/settings/ai-moderation");
  const openReports = async (): Promise<void> => page.getByRole("tab", { name: context.t("settings.ai.tabs.reports"), exact: true }).click();
  const mode = page.getByRole("combobox", { name: context.t("settings.tickets.voice.mode.label"), exact: true });
  await openReports();
  await mode.click();
  await page.getByRole("option", { name: context.t("settings.tickets.voice.mode.onOpen"), exact: true }).click();
  const save = page.getByRole("button", { name: context.t("settings.saveBar.save"), exact: true });
  await save.waitFor();
  expect(await save.isDisabled(), "report transcription could be saved before its warning was accepted");
  await page.getByRole("checkbox", { name: context.t("settings.tickets.voice.acknowledge"), exact: true }).check();
  await saveSettings(page, context);
  const saved = (await context.api(AiEndpoints.moderation)).json;
  expect(jsonString(saved, "reportTranscription") === "REPORT_TRANSCRIPTION_MODE_ON_OPEN", "the transcription mode was not saved");
  expect(hasInJson(jsonField(saved, "acknowledgements"), (entry) => jsonString(entry, "kind") === "PROCESSING_ACKNOWLEDGEMENT_KIND_REPORT_TRANSCRIPTION"),
    "the report transcription acknowledgement was not recorded");
  await page.reload();
  await openReports();
  await mode.click();
  await page.getByRole("option", { name: context.t("settings.tickets.voice.mode.off"), exact: true }).click();
  expect(await page.getByRole("checkbox", { name: context.t("settings.tickets.voice.acknowledge"), exact: true }).count() === 0,
    "the warning asks again after it was accepted");
  await saveSettings(page, context);
  const restored = (await context.api(AiEndpoints.moderation)).json;
  expect(jsonString(restored, "reportTranscription") === "REPORT_TRANSCRIPTION_MODE_OFF", "report transcription was not switched off again");
}

export const VOICE_REPORTS_SETTINGS: Flow = {
  name: "settings/ai-moderation: report voice transcription is switched on with its acknowledgement and switched off again",
  async run(context) {
    await withTranscriptionStub(context, async () => voiceReportsSettings(context));
  },
};

async function defaultLanguage(context: FlowContext): Promise<{ code: string; expectedVersion: unknown }> {
  const current = (await expectOk(context, "GET", Endpoints.generalSettings)).json;
  const code = jsonString(jsonField(current, "data"), "defaultLanguage");
  if (code === null) throw new Error("the general settings name no default language");
  return { code, expectedVersion: settingsVersion(current) };
}

async function saveDefaultLanguage(context: FlowContext, code: string): Promise<void> {
  const { expectedVersion } = await defaultLanguage(context);
  await expectOk(context, "PATCH", Endpoints.generalSettings, { expectedVersion, defaultLanguage: code });
}

export const DEFAULT_LANGUAGE: Flow = {
  name: "settings/panel: the default language saves and survives a reload",
  async run(context) {
    const { code: before } = await defaultLanguage(context);
    expect(before !== "de", "the seeded default language is already German");
    const chosen = jsonString((await expectOk(context, "GET", "/v1/panel/auth/me")).json, "language") ?? "";
    const afterwards = chosen === "" ? localeLookup("de") : context.t;
    const page = await context.page(true);
    await context.open(page, "/panel/settings/panel");
    try {
      await page.getByRole("combobox", { name: context.t("settings.general.defaultLanguage"), exact: true }).click();
      await page.getByRole("option", { name: "Deutsch", exact: true }).click();
      await saveSettings(page, context);
      await page.reload();
      await visible(page.getByRole("combobox", { name: afterwards("settings.general.defaultLanguage"), exact: true }).getByText("Deutsch", { exact: true }));
      expect((await defaultLanguage(context)).code === "de", "the default language was not stored");
    } finally {
      await saveDefaultLanguage(context, before);
    }
  },
};

export const PASSKEY_ASKS_AFTER_SAVE: Flow = {
  name: "settings/security: adding a passkey asks the server only after its name is saved",
  async run(context) {
    const registration = "/v1/panel/auth/webauthn/register/options";
    const page = await context.page(true);
    await rewriteAnswers(page, "/v1/public/settings", (settings) => ({ ...settings, passkeyRpId: "127.0.0.1" }));
    let registrations = 0;
    page.on("request", (request) => {
      if (new URL(request.url()).pathname === registration) registrations += 1;
    });
    await context.open(page, "/panel/settings/security");
    await page.getByRole("button", { name: context.t("settings.passkey.addPasskey"), exact: true }).click();
    const dialog = page.getByRole("dialog", { name: context.t("settings.passkey.nameYourPasskey") });
    await dialog.getByRole("textbox", { name: context.t("settings.passkey.nameYourPasskey"), exact: true }).fill("Flow key");
    expect(registrations === 0, "the passkey registration started before the name was saved");
    await requestDuring(page, registration, async () => dialog.getByRole("button", { name: context.t("common.save"), exact: true }).click());
  },
};

export const EDITOR_KEEPS_TYPED_TEXT: Flow = {
  name: "settings/punishment-types: a click beside the dialog keeps the typed text",
  async run(context) {
    const text = "Flow: not saved yet";
    const page = await context.page(true);
    await context.open(page, "/panel/settings/punishment-types");
    await page.getByRole("button", { name: context.t("settings.punishment.addNewType"), exact: true }).click();
    const dialog = page.getByRole("dialog");
    const name = dialog.getByRole("textbox", { name: context.t("settings.punishment.punishmentName"), exact: true });
    await name.fill(text);
    await page.mouse.click(OUTSIDE_THE_DIALOG.x, OUTSIDE_THE_DIALOG.y);
    expect((await dialog.getAttribute("data-state")) === "open", "a click beside the dialog closed it");
    expect((await name.inputValue()) === text, "a click beside the dialog changed the typed text");
  },
};

export const LENGTH_EDITED_IN_ITS_CELL: Flow = {
  name: "settings/punishment-types: a length edited in its cell is saved, and unsaved changes block the way back",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/settings/punishment-types");
    await page.locator(`a[href="${EDITED_TYPE}"]`).click();
    const openLengths = async () => page.getByRole("tab", { name: context.t("settings.page.lengths"), exact: true }).click();
    const cell = page.getByRole("row").filter({ hasText: context.t("settings.punishmentTypeDialog.firstOffense") }).getByRole("button").first();
    await openLengths();
    await cell.click();
    const length = page.getByRole("table").getByRole("spinbutton");
    await length.fill("5");
    await length.press("Enter");
    await visible(cell.filter({ hasText: "5" }));
    await page.getByRole("link", { name: context.t("common.back"), exact: true }).click();
    const warning = page.getByRole("alert").filter({ hasText: context.t("settings.saveBar.unsaved") });
    await warning.waitFor({ state: "attached" });
    expect(new URL(page.url()).pathname === EDITED_TYPE, "the editor closed with unsaved changes");
    await warning.waitFor({ state: "detached" });
    await saveSettings(page, context);
    await page.reload();
    await openLengths();
    await visible(cell.filter({ hasText: "5" }));
  },
};

export const ROLE_CREATED_AND_EDITED: Flow = {
  name: "settings/roles: a new role opens its editor, and its permissions are found, saved, and kept",
  async run(context) {
    const page = await context.page(true);
    const name = "Flow Builder";
    await context.open(page, "/panel/settings/roles");
    await page.getByRole("button", { name: context.t("settings.roles.createRole"), exact: true }).click();
    const dialog = page.getByRole("dialog");
    await dialog.getByRole("textbox", { name: context.t("settings.roles.roleName"), exact: true }).fill(name);
    await dialog.getByRole("button", { name: context.t("settings.roles.createRole"), exact: true }).click();
    await visible(page.getByRole("heading", { name, exact: true, level: 2 }));
    const permission = (key: string) => page.getByRole("switch", { name: context.t(`settings.roles.permissionName.${key}`), exact: true });
    const openPermissions = async () => page.getByRole("tab", { name: context.t("settings.roles.permissions"), exact: true }).click();
    await openPermissions();
    await page.getByRole("searchbox", { name: context.t("settings.roles.searchPermissions"), exact: true }).fill(context.t("settings.roles.permissionName.ticketManage"));
    await permission("punishmentView").waitFor({ state: "detached" });
    await permission("ticketManage").click();
    expect(await permission("ticketManageTags").isDisabled(), "a permission under a granted one can still be switched");
    expect((await permission("ticketManageTags").getAttribute("aria-checked")) === "true", "a permission under a granted one is shown as off");
    await saveSettings(page, context);
    await page.reload();
    await openPermissions();
    await visible(permission("ticketManage"));
    expect((await permission("ticketManage").getAttribute("aria-checked")) === "true", "the saved permission is off after a reload");
    expect((await permission("punishmentView").getAttribute("aria-checked")) === "false", "a permission nobody granted is on after a reload");
  },
};

export const STORAGE_DRAFT_SURVIVES_A_FAILED_REFRESH: Flow = {
  name: "settings/storage: a typed access key survives a failed refresh of the page",
  async run(context) {
    const typed = "FLOWACCESSKEY";
    const storage = "/v1/panel/settings/storage";
    const page = await context.page(true);
    await context.open(page, "/panel/settings/storage");
    const accessKey = page.getByRole("textbox", { name: context.t("settings.storage.s3.accessKey"), exact: true });
    await accessKey.fill(typed);
    const { code: language } = await defaultLanguage(context);
    await failRequests(page, storage, HttpStatus.badRequest);
    let refusals = 0;
    page.on("response", (response) => {
      if (new URL(response.url()).pathname === storage) refusals += 1;
    });
    await eventually(async () => {
      await saveDefaultLanguage(context, language);
      return refusals > 1;
    }, "the storage page did not load its settings again after another settings change");
    expect((await accessKey.inputValue()) === typed, "a failed refresh cleared the typed access key");
  },
};

export const SESSION_LIST_RETRY: Flow = {
  name: "settings/security: sessions that cannot be loaded say so and load again on Retry",
  async run(context) {
    const page = await context.page(true);
    const restore = await failRequests(page, "/v1/panel/auth/sessions", 500);
    await context.open(page, "/panel/settings/security");
    const failure = page.getByRole("alert").filter({ hasText: context.t("settings.sessions.loadFailed") });
    await visible(failure);
    await restore();
    await failure.getByRole("button", { name: context.t("common.retry"), exact: true }).click();
    await visible(page.getByText(`[${context.t("settings.sessions.current")}]`, { exact: true }));
  },
};

const UPDATES = "/v1/panel/updates";
const ROLLOUT_VERSION = "99.1.0";

type RolloutStep = "preparing" | "restarting" | "none";

function rolloutAnswer(status: Record<string, unknown>, step: RolloutStep): Record<string, unknown> {
  const pluginVersion = jsonString(status, "currentVersion");
  const server = (name: string, update: object) => ({ id: name, name, platform: "SPIGOT", pluginVersion, connected: true, ...update });
  const servers = [
    server("lobby", step === "restarting"
      ? { pluginVersion: ROLLOUT_VERSION, update: { status: "SERVER_UPDATE_STATUS_CURRENT", version: ROLLOUT_VERSION } }
      : { update: { status: "SERVER_UPDATE_STATUS_READY", version: ROLLOUT_VERSION } }),
    server("survival", {
      update: {
        status: "SERVER_UPDATE_STATUS_BLOCKED",
        version: ROLLOUT_VERSION,
        problem: "SERVER_UPDATE_PROBLEM_REQUIREMENT_UNMET",
        requirement: { name: "java", needed: "25", installed: "21" },
      },
      requirementLabel: "Java",
    }),
    server("events", { connected: false }),
  ];
  return step === "none"
    ? { ...status, servers: [] }
    : { ...status, servers, rollout: { version: ROLLOUT_VERSION, phase: `SERVER_ROLLOUT_PHASE_${step.toUpperCase()}`, panelReady: true, continued: step === "restarting" } };
}

export const SERVER_ROLLOUT: Flow = {
  name: "settings/updates: a rollout names the servers that hold it back, continues without them, and is cancelled",
  async run(context) {
    const page = await context.page(true);
    const status = JSON_OBJECT.parse((await expectOk(context, "GET", UPDATES)).json);
    let step: RolloutStep = "preparing";
    await rewriteAnswers(page, UPDATES, (answer) => rolloutAnswer(answer, step));
    const moveTo = async (action: string, next: RolloutStep): Promise<void> => {
      await page.route((url) => url.pathname === `${UPDATES}/rollout/${action}`, async (route) => {
        step = next;
        await route.fulfill({ json: rolloutAnswer(status, next) });
      });
    };
    await moveTo("continue", "restarting");
    await moveTo("cancel", "none");
    const version = { version: ROLLOUT_VERSION };
    const heading = (key: string) => page.getByRole("heading", { name: context.t(key, version), exact: true });
    const button = (key: string) => page.getByRole("button", { name: context.t(key), exact: true });
    const confirmation = page.getByRole("alertdialog");
    const confirm = async (key: string, servers: string): Promise<void> => {
      await button(key).click();
      await visible(confirmation.filter({ hasText: servers }));
      await confirmation.getByRole("button", { name: context.t(key), exact: true }).click();
    };

    await context.open(page, "/panel/settings/updates");
    await visible(heading("updates.rollout.preparing"));
    await visible(page.getByRole("listitem").filter({ hasText: "survival" })
      .getByText(context.t("settings.updates.requirement.older", { name: "Java", needed: "25", installed: "21" }), { exact: true }));
    await visible(button("common.tryAgain"));
    await confirm("updates.rollout.continue", "survival and events");
    await visible(heading("updates.rollout.restarting"));
    await button("updates.rollout.continue").waitFor({ state: "detached" });
    await confirm("updates.rollout.cancel", "lobby");
    await heading("updates.rollout.restarting").waitFor({ state: "detached" });
  },
};

type SettingsEdit =
  | { page: string; item?: string; tab?: string; role: "textbox" | "spinbutton"; label: string; value: string }
  | { page: string; role: "advanced"; tab?: string; label: string; value: string }
  | { page: string; role: "cell"; tab: string; label: string; value: string }
  | { page: string; role: "switch"; label: string }
  | { page: string; role: "dialog"; open: string; label: string; value: string };

export const SETTINGS_EDITS: readonly SettingsEdit[] = [
  { page: "profile", role: "textbox", label: "settings.panelDisplayName", value: "Flow Admin" },
  { page: "webhooks", role: "textbox", label: "settings.webhook.botName", value: "modl flow" },
  { page: "webhooks", item: "newTickets", role: "textbox", label: "settings.webhook.embedTitle", value: "Flow ticket" },
  { page: "roles", item: "moderator", role: "textbox", label: "settings.tickets.descriptionOptional", value: "Flow role description" },
  { page: "punishment-types", item: "6", role: "textbox", label: "settings.page.staffDescription", value: "Flow staff description" },
  { page: "punishment-types", role: "cell", tab: "settings.groups.general", label: "settings.punishment.pointExpiry", value: "7" },
  { page: "player-addresses", role: "spinbutton", label: "settings.playerAddresses.sharedLimitLabel", value: "12" },
  { page: "replays", role: "switch", label: "settings.replays.enabled" },
  { page: "voice-chat", role: "switch", label: "voice.mutes.enforce" },
  { page: "live-moderation", role: "advanced", tab: "settings.live.tabs.actions", label: "settings.live.outcomes.ticketsPerDay", value: "40" },
  { page: "forms", role: "switch", label: "settings.tickets.requireEmailForCreation" },
  { page: "labels", role: "dialog", open: "settings.tickets.editLabel", label: "settings.tickets.name", value: "Flow label" },
  { page: "quick-replies", role: "dialog", open: "settings.tickets.editCategory", label: "settings.tickets.categoryName", value: "Flow category" },
  { page: "ai-moderation", role: "advanced", tab: "settings.ai.provider", label: "settings.ai.limits.callsPerHour", value: "50" },
  { page: "transcription", role: "advanced", label: "settings.transcription.limits.maxMinutesPerClip", value: "9" },
  { page: "homepage", role: "textbox", label: "settings.homepage.tagline", value: "Flow tagline" },
  { page: "theme", role: "textbox", label: "settings.theme.primaryColor", value: "#1e88e5" },
  { page: "theme", tab: "settings.pages.customCss", role: "textbox", label: "settings.pages.customCss", value: ".flow{color:red}" },
  { page: "storage", role: "spinbutton", label: "settings.storage.limits.maxUploadMb.label", value: "90" },
  { page: "data-retention", role: "spinbutton", label: "settings.dataRetention.auditLog", value: "400" },
  { page: "updates", role: "switch", label: "settings.updates.prereleases" },
];

export const SETTINGS_WITHOUT_AN_EDIT: Readonly<Record<string, string>> = {
  security: "every control there changes how the owner signs in; the passkey and session flows open it",
  panel: "the default language flow edits it and puts the language back",
  "minecraft-servers": "a new server key is shown once, so nothing there is saved and read back",
  email: "a mail server is saved only after it answers; the mail flow checks the refusal",
  members: "members change by invitation; the staff flows invite, accept, and move them",
  "sign-in": "Password needs an owner password; its own flow checks that",
  knowledgebase: "articles are content, not a saved form; its own flow writes one",
  database: "saving there moves the database and restarts the panel",
  status: "it only shows the state of the panel",
};

async function editInDialog(page: Page, context: FlowContext, edit: Extract<SettingsEdit, { role: "dialog" }>): Promise<Locator> {
  await page.getByRole("button", { name: context.t(edit.open), exact: true }).first().click();
  const dialog = page.getByRole("dialog");
  const field = dialog.getByRole("textbox", { name: context.t(edit.label), exact: true });
  await field.waitFor();
  return field;
}

async function editInAdvanced(page: Page, context: FlowContext, edit: Extract<SettingsEdit, { role: "advanced" }>): Promise<Locator> {
  if (edit.tab !== undefined) await page.getByRole("tab", { name: context.t(edit.tab), exact: true }).click();
  await page.getByRole("button", { name: context.t("common.advanced"), exact: true }).click();
  return page.getByRole("spinbutton", { name: context.t(edit.label), exact: true });
}

async function openField(page: Page, context: FlowContext, edit: SettingsEdit): Promise<Locator> {
  switch (edit.role) {
    case "dialog":
      return editInDialog(page, context, edit);
    case "advanced":
      return editInAdvanced(page, context, edit);
    case "cell":
      await page.getByRole("tab", { name: context.t(edit.tab), exact: true }).click();
      return page.getByRole("row").filter({ hasText: context.t(edit.label) }).getByRole("button").first();
    case "textbox":
    case "spinbutton":
      if (edit.tab !== undefined) await page.getByRole("tab", { name: context.t(edit.tab), exact: true }).click();
      return page.getByRole(edit.role, { name: context.t(edit.label), exact: true }).first();
    case "switch":
      return page.getByRole(edit.role, { name: context.t(edit.label), exact: true }).first();
  }
}

async function applyEdit(page: Page, context: FlowContext, edit: SettingsEdit, field: Locator): Promise<void> {
  switch (edit.role) {
    case "switch":
      await field.click();
      break;
    case "cell": {
      const number = page.getByRole("table").getByRole("spinbutton");
      const before = await field.innerText();
      await field.click();
      await number.fill(edit.value);
      await number.press("Escape");
      await visible(field);
      expect((await field.innerText()) === before, `Escape changed ${context.t(edit.label)} from "${before}" to "${await field.innerText()}"`);
      await field.click();
      await number.fill(edit.value);
      await number.press("Enter");
      break;
    }
    case "textbox":
    case "spinbutton":
    case "advanced":
      await field.fill(edit.value);
      break;
    case "dialog":
      await field.fill(edit.value);
      await page.getByRole("dialog").getByRole("button", { name: context.t("common.save"), exact: true }).click();
      await page.getByRole("dialog").waitFor({ state: "hidden" });
      break;
  }
  await saveSettings(page, context);
}

export function settingsFlow(edit: SettingsEdit): Flow {
  return {
    name: `settings/${edit.page}: ${edit.label} saves and survives a reload`,
    async run(context) {
      const name = context.t(edit.label);
      const page = await context.page(true);
      await context.open(page, `/panel/settings/${edit.page}${"item" in edit ? `/${edit.item}` : ""}`);
      const field = await openField(page, context, edit);
      await field.waitFor();
      const before = edit.role === "switch" ? await field.getAttribute("aria-checked") : null;
      await applyEdit(page, context, edit, field);
      await page.reload();
      switch (edit.role) {
        case "switch":
          await field.waitFor();
          expect((await field.getAttribute("aria-checked")) !== before, `${name} did not stay changed`);
          break;
        case "cell":
          await openField(page, context, edit);
          await visible(field.filter({ hasText: edit.value }));
          break;
        case "textbox":
        case "spinbutton":
          await field.waitFor();
          expect((await field.inputValue()) === edit.value, `${name} reads "${await field.inputValue()}" after a reload`);
          break;
        case "advanced":
        case "dialog": {
          const reopened = await openField(page, context, edit);
          await reopened.waitFor();
          expect((await reopened.inputValue()) === edit.value, `${name} reads "${await reopened.inputValue()}" after a reload`);
          break;
        }
      }
    },
  };
}
