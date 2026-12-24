import type { Page } from "playwright-core";
import { BotPool, entryTarget } from "../../lib/bots/pool";
import { offlineUuid } from "../../lib/util";
import type { VideoContext, VideoDefinition } from "../definition";
import type { StepLabel } from "../labels";
import type { Segment } from "../studio/segment";
import type { PanelBrowser } from "../studio/studio";
import { centreOf, dismissNoticeIfShown, openRenderedPage, openRenderedSettings } from "./panel-navigation";
import { claimOffCamera, publishPanel } from "./stage";

const PLAYER = "Steve";
const TYPE = "Chat Abuse";
const MUTE = "Manual Mute";
const HOURS = "2";
const REASON = "Shouting in voice chat";
const PANEL_ENTRY = { x: 640, y: 400 };
const STEP_TIMEOUT_MS = 20_000;

const LABELS = {
  settings: { page: "Voice-Chat", text: "Settings > Moderation > Voice chat" },
  types: { page: "Permissions", text: "Settings > Moderation > Punishment types" },
  scope: { page: "Voice-Chat", text: "Chat and voice (the default)" },
  apply: { page: "Voice-Chat", text: "when they apply the mute" },
  window: { page: "Voice-Chat", text: "the player window shows them" },
} as const satisfies Record<string, StepLabel>;

const SPEECH = {
  intro: "Hey guys, welcome to the voice chat tutorial for modl. Your chat mutes can also mute players in Simple Voice Chat and Plasmo Voice.",
  settings: "There is nothing to configure. Under Moderation, Voice chat, Enforce voice mutes is on from the start.",
  types: "Every punishment type that mutes decides what it covers. Open one under Punishment types.",
  scope: "Under Mutes, pick Chat, Chat and voice, or Voice. Chat and voice is the default.",
  apply: "Staff can also decide for a single mute. Here, we mute Steve for two hours.",
  option: "Mute voice chat is already on. Turn it off to mute only the chat.",
  window: "The player window shows what the mute covers.",
} as const;

async function recordSettings(context: VideoContext, browser: PanelBrowser, origin: string): Promise<Segment> {
  const take = await browser.take("voice-settings");
  const page = take.page;
  await openRenderedSettings(page, origin, "voice-chat", "Voice chat");
  const pointer = take.pointer(PANEL_ENTRY);
  await take.start();
  await pointer.appear();
  await take.say(context.speech(SPEECH.intro));
  await take.untilSilent();
  await pointer.label(context.text(LABELS.settings));
  await take.say(context.speech(SPEECH.settings));
  await pointer.moveTo(await centreOf(page.getByRole("switch", { name: "Enforce voice mutes" })));
  await take.untilSilent();
  await pointer.settleLabel();
  const segment = await take.stop();
  await page.close();
  return segment;
}

async function recordScope(context: VideoContext, browser: PanelBrowser, origin: string): Promise<Segment> {
  const take = await browser.take("mute-scope");
  const page = take.page;
  await openRenderedSettings(page, origin, "punishment-types", "Punishment types");
  const pointer = take.pointer(PANEL_ENTRY);
  await take.start();
  await pointer.appear();
  await pointer.label(context.text(LABELS.types));
  await take.say(context.speech(SPEECH.types));
  const configure = page.getByRole("button", { name: "Configure", exact: true });
  const row = page.locator("div").filter({ has: page.getByText(TYPE, { exact: true }) }).filter({ has: configure }).last();
  await pointer.click(row.getByRole("button", { name: "Configure", exact: true }));
  const dialog = page.getByRole("dialog");
  const scope = dialog.getByRole("combobox", { name: "Mutes", exact: true });
  await scope.waitFor({ timeout: STEP_TIMEOUT_MS });
  await scope.scrollIntoViewIfNeeded();
  await take.untilSilent();
  await pointer.label(context.text(LABELS.scope));
  await take.say(context.speech(SPEECH.scope));
  await pointer.click(scope);
  await take.untilSilent();
  await pointer.click(page.getByRole("option", { name: "Chat and voice", exact: true }));
  await pointer.click(dialog.getByRole("button", { name: "Cancel", exact: true }));
  await pointer.settleLabel();
  const segment = await take.stop();
  await page.close();
  return segment;
}

async function openPlayerWindow(page: Page, origin: string): Promise<void> {
  const window = page.getByRole("dialog", { name: PLAYER });
  await openRenderedPage(page, `${origin}/panel?player=${offlineUuid(PLAYER)}`, window.getByRole("tab", { name: "Punish", exact: true }));
}

async function recordMute(context: VideoContext, browser: PanelBrowser, origin: string): Promise<Segment> {
  const notice = await browser.page();
  await notice.goto(`${origin}/panel`);
  await dismissNoticeIfShown(notice);
  await notice.close();
  const take = await browser.take("voice-mute");
  const page = take.page;
  await openPlayerWindow(page, origin);
  const window = page.getByRole("dialog", { name: PLAYER });
  const pointer = take.pointer(PANEL_ENTRY);
  await take.start();
  await pointer.appear();
  await pointer.label(context.text(LABELS.apply));
  await take.say(context.speech(SPEECH.apply));
  await pointer.click(window.getByRole("tab", { name: "Punish", exact: true }));
  await pointer.click(window.getByRole("button", { name: MUTE, exact: true }));
  await pointer.replace(window.getByRole("spinbutton", { name: "Duration" }), HOURS);
  await pointer.type(window.getByRole("textbox", { name: "Reason (shown to player)" }), REASON);
  await take.untilSilent();
  await take.say(context.speech(SPEECH.option));
  await pointer.moveTo(await centreOf(window.getByRole("checkbox", { name: "Mute voice chat", exact: true })));
  await take.untilSilent();
  await pointer.click(window.getByRole("button", { name: /^Apply/ }));
  await pointer.click(window.getByRole("tab", { name: "History", exact: true }));
  await window.getByText(REASON).first().waitFor({ timeout: STEP_TIMEOUT_MS });
  await pointer.label(context.text(LABELS.window));
  await take.say(context.speech(SPEECH.window));
  await take.untilSilent();
  await pointer.hold(1500);
  await pointer.settleLabel();
  const segment = await take.stop();
  await page.close();
  return segment;
}

async function record(context: VideoContext): Promise<Segment[]> {
  const origin = await publishPanel(context);
  const browser = await context.studio.panelBrowser();
  await claimOffCamera(context, browser, origin);
  const target = entryTarget(context.environment.state);
  const bots = new BotPool(() => target, context.logger);
  try {
    await bots.join(PLAYER);
    const settings = await recordSettings(context, browser, origin);
    const scope = await recordScope(context, browser, origin);
    const mute = await recordMute(context, browser, origin);
    return [settings, scope, mute];
  } finally {
    bots.quitAll();
  }
}

export const voiceMutes: VideoDefinition = {
  id: "voice-mutes",
  title: "Mute players in voice chat",
  wikiPage: "Voice-Chat",
  topology: "standalone",
  voice: "svc",
  labels: Object.values(LABELS),
  presentation: "narrated",
  narration: Object.values(SPEECH),
  record,
};
