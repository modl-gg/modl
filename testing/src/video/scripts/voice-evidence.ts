import type { TestBot } from "../../lib/bots/bot";
import { BotPool, entryTarget } from "../../lib/bots/pool";
import { PlayerCommands, PlayerNotices, REPORT_TICKET_ID } from "../../lib/contract";
import { sleep } from "../../lib/util";
import type { VoiceClient } from "../../lib/voice/client";
import { voiceClientFor } from "../../lib/voice/hosts";
import { ATTACH_VOICE, VOICE_OFFER_MS, VOICE_WILL_BE_CAPTURED } from "../../scenarios/voice-evidence-support";
import type { VideoContext, VideoDefinition } from "../definition";
import type { StepLabel } from "../labels";
import type { Segment } from "../studio/segment";
import type { PanelBrowser } from "../studio/studio";
import { centreOf, openRenderedPage, openRenderedSettings, saveSettings } from "./panel-navigation";
import { awaitVoiceEvidence, claimOffCamera, harnessOwner, LOOPBACK_PANEL_URL, publishLoopbackPanel } from "./stage";

const TARGET = "Steve";
const REPORTER = "Alex";
const PANEL_ENTRY = { x: 640, y: 400 };
const VOICE_CONNECT_MS = 30_000;
const NOTICE_MS = 15_000;
const TICKET_MS = 40_000;
const TARGET_FRAMES = 400;
const REPORTER_FRAMES = 150;
const REPORT_CHOICES = [/Cheating/i, /Skip Details/i] as const;
const CONFIRM_REPORT = /Confirm Report/i;

const LABELS = {
  settings: { page: "Voice-Chat", text: "Settings > Moderation > Voice chat" },
  save: { page: "Voice-Chat", text: "Save voice clips with reports" },
  listen: { page: "Voice-Chat", text: "Listen on a ticket" },
  lanes: { page: "Voice-Chat", text: "one lane per speaker" },
  solo: { page: "Voice-Chat", text: "play only that speaker" },
} as const satisfies Record<string, StepLabel>;

const SPEECH = {
  intro: "Hey guys, welcome to the voice evidence tutorial for modl. Reports can carry a clip of what was said in voice chat.",
  enable: "It is off by default. Under Moderation, Voice chat, turn on Save voice clips with reports.",
  acknowledge: "Tell your players first, then confirm it here. In game, everyone who joins voice chat also sees a notice.",
  save: "Save, and your servers start right away.",
  report: "When a player reports someone they just heard, the report menu offers Attach Voice. Alex has just reported Steve that way.",
  listen: "On the ticket, Listen opens the clip.",
  lanes: "Every speaker has a lane, with the reported player first.",
  solo: "Use the headphones to play only one speaker.",
} as const;

interface Speaker {
  readonly bot: TestBot;
  readonly voice: VoiceClient;
}

async function recordEnabling(context: VideoContext, browser: PanelBrowser, origin: string): Promise<Segment> {
  const take = await browser.take("voice-evidence-settings");
  const page = take.page;
  await openRenderedSettings(page, origin, "voice-chat", "Voice chat");
  const pointer = take.pointer(PANEL_ENTRY);
  await take.start();
  await pointer.appear();
  await take.say(context.speech(SPEECH.intro));
  await take.untilSilent();
  await pointer.label(context.text(LABELS.settings));
  await take.say(context.speech(SPEECH.enable));
  await take.untilSilent();
  await pointer.label(context.text(LABELS.save));
  await pointer.click(page.getByRole("switch", { name: "Save voice clips with reports" }));
  await take.say(context.speech(SPEECH.acknowledge));
  await pointer.click(page.getByRole("checkbox", { name: "My players are told that voice chat is recorded" }));
  await take.untilSilent();
  await take.say(context.speech(SPEECH.save));
  await saveSettings(page, pointer);
  await take.untilSilent();
  await pointer.settleLabel();
  const segment = await take.stop();
  await page.close();
  return segment;
}

async function joinVoice(context: VideoContext, bots: BotPool, voices: VoiceClient[], name: string): Promise<Speaker> {
  const bot = await bots.join(name);
  const since = bot.lastSeq;
  const voice = voiceClientFor(context.environment.state.options, bot.pluginChannels(), context.logger);
  voices.push(voice);
  await voice.connect(VOICE_CONNECT_MS);
  await bot.awaitMessage(PlayerNotices.voiceProcessingNotice, NOTICE_MS, since);
  return { bot, voice };
}

async function reportWithVoice(reporter: TestBot, target: string): Promise<string> {
  await reporter.openWindow(PlayerCommands.report(target));
  for (const choice of REPORT_CHOICES) {
    const slot = reporter.findSlot(choice);
    if (slot === null) throw new Error(`the report menu has no item matching ${choice.toString()}`);
    await reporter.clickAndAwaitWindow(slot.slot);
  }
  const voice = await reporter.slotWithin(ATTACH_VOICE, VOICE_OFFER_MS);
  if (voice === null) throw new Error("the report menu never offered Attach Voice");
  await reporter.clickUntilShown(voice.slot, VOICE_WILL_BE_CAPTURED);
  const confirm = reporter.findSlot(CONFIRM_REPORT);
  if (confirm === null) throw new Error("the report menu has no Confirm Report button");
  const since = reporter.lastSeq;
  await reporter.clickSlot(confirm.slot);
  const message = await reporter.awaitMessage(REPORT_TICKET_ID, TICKET_MS, since);
  const ticketId = REPORT_TICKET_ID.exec(message.text)?.[1];
  if (ticketId === undefined) throw new Error(`no ticket id in "${message.text}"`);
  return ticketId;
}

async function reportOffCamera(context: VideoContext): Promise<string> {
  const target = entryTarget(context.environment.state);
  const bots = new BotPool(() => target, context.logger);
  const voices: VoiceClient[] = [];
  try {
    const steve = await joinVoice(context, bots, voices, TARGET);
    const alex = await joinVoice(context, bots, voices, REPORTER);
    const since = Date.now();
    await steve.voice.speak("pangram", TARGET_FRAMES);
    await alex.voice.speak("pangram", REPORTER_FRAMES);
    await sleep(1000);
    if (alex.voice.heardFrom(steve.voice.uuid, since).length === 0) throw new Error(`${REPORTER} did not hear ${TARGET} in voice chat`);
    return await reportWithVoice(alex.bot, TARGET);
  } finally {
    for (const voice of voices) voice.close();
    bots.quitAll();
  }
}

async function recordListening(context: VideoContext, browser: PanelBrowser, origin: string, ticketId: string): Promise<Segment> {
  const take = await browser.take("voice-clip");
  const page = take.page;
  const listen = page.getByRole("button", { name: "Listen", exact: true });
  await openRenderedPage(page, `${origin}/panel/tickets/${encodeURIComponent(ticketId)}`, listen);
  const pointer = take.pointer(PANEL_ENTRY);
  await take.start();
  await pointer.appear();
  await take.say(context.speech(SPEECH.report));
  await take.untilSilent();
  await pointer.label(context.text(LABELS.listen));
  await take.say(context.speech(SPEECH.listen));
  await pointer.click(listen);
  const clip = page.getByRole("dialog", { name: TARGET });
  const play = clip.getByRole("button", { name: "Play", exact: true });
  await play.waitFor({ timeout: 20_000 });
  await take.untilSilent();
  await pointer.label(context.text(LABELS.lanes));
  await take.say(context.speech(SPEECH.lanes));
  await pointer.click(play);
  await take.untilSilent();
  await pointer.label(context.text(LABELS.solo));
  await take.say(context.speech(SPEECH.solo));
  const solo = clip.getByRole("button", { name: `Play only ${TARGET}`, exact: true });
  await pointer.moveTo(await centreOf(solo));
  await pointer.click(solo);
  await take.untilSilent();
  await pointer.hold(2000);
  await pointer.hide();
  await pointer.settleLabel();
  const segment = await take.stop();
  await page.close();
  return segment;
}

async function record(context: VideoContext): Promise<Segment[]> {
  const { environment } = context;
  const origin = publishLoopbackPanel(context);
  const browser = await context.studio.panelBrowser();
  await claimOffCamera(context, browser, origin, { owner: harnessOwner(environment), panelUrl: LOOPBACK_PANEL_URL });
  const enabling = await recordEnabling(context, browser, origin);
  await awaitVoiceEvidence(environment, environment.state.coreServer);
  const ticketId = await reportOffCamera(context);
  const listening = await recordListening(context, browser, origin, ticketId);
  return [enabling, listening];
}

export const voiceEvidence: VideoDefinition = {
  id: "voice-evidence",
  title: "Voice clips with reports",
  wikiPage: "Voice-Chat",
  topology: "standalone",
  voice: "svc",
  labels: Object.values(LABELS),
  presentation: "narrated",
  narration: Object.values(SPEECH),
  record,
};
