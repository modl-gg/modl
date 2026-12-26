import type { TestBot, WindowSlot } from "./bots/bot";
import { PlayerCommands, REPORT_TICKET_ID } from "./contract";

const CATEGORY = /Cheating/i;
const REPLAY_STEP_MARKER = /Capture Replay/i;
const REPLAY_STEP_SKIP = /^\s*Skip\s*$/i;
const SKIP_DETAILS = /Skip Details/i;
const CONFIRM_REPORT = /Confirm Report/i;
const TICKET_ID_TIMEOUT_MS = 40_000;

export const ATTACH_VOICE = /Attach Voice/i;
export const VOICE_OFFER_MS = 3000;
export const VOICE_WILL_BE_CAPTURED = /Voice will be captured/i;

export interface ReportOutcome {
  ticketId: string;
  voiceOffered: boolean;
  confirmedAfter: number;
}

function requiredSlot(bot: TestBot, pattern: RegExp, menu: string): WindowSlot {
  const slot = bot.findSlot(pattern);
  if (slot === null) throw new Error(`the ${menu} has no item matching ${String(pattern)}`);
  return slot;
}

export async function passOptionalReplayStep(bot: TestBot): Promise<void> {
  if (bot.findSlot(REPLAY_STEP_MARKER) === null) return;
  await bot.clickAndAwaitWindow(requiredSlot(bot, REPLAY_STEP_SKIP, "replay step").slot);
}

export async function reportThroughMenus(reporter: TestBot, target: string, attachVoice: boolean): Promise<ReportOutcome> {
  await reporter.openWindow(PlayerCommands.report(target));
  await reporter.clickAndAwaitWindow(requiredSlot(reporter, CATEGORY, "report menu").slot);
  await passOptionalReplayStep(reporter);
  await reporter.clickAndAwaitWindow(requiredSlot(reporter, SKIP_DETAILS, "details menu").slot);
  const voice = await reporter.slotWithin(ATTACH_VOICE, VOICE_OFFER_MS);
  if (voice !== null && attachVoice) await reporter.clickUntilShown(voice.slot, VOICE_WILL_BE_CAPTURED);
  const confirm = requiredSlot(reporter, CONFIRM_REPORT, "confirm menu");
  const confirmedAfter = reporter.lastSeq;
  await reporter.clickSlot(confirm.slot);
  const message = await reporter.awaitMessage(REPORT_TICKET_ID, TICKET_ID_TIMEOUT_MS, confirmedAfter);
  const ticketId = REPORT_TICKET_ID.exec(message.text)?.[1];
  if (ticketId === undefined) throw new Error(`no ticket id in "${message.text}"`);
  return { ticketId, voiceOffered: voice !== null, confirmedAfter };
}
