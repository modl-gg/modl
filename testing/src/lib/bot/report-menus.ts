import type { TestBot, WindowSlot } from "./bot";
import { PlayerCommands, REPORT_TICKET_ID } from "../contract/contract";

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
  confirmedAfter: number;
}

export interface VoiceReportOutcome extends ReportOutcome {
  voiceOffered: boolean;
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

async function openConfirmMenu(reporter: TestBot, target: string): Promise<void> {
  await reporter.openWindow(PlayerCommands.report(target));
  await reporter.clickAndAwaitWindow(requiredSlot(reporter, CATEGORY, "report menu").slot);
  await passOptionalReplayStep(reporter);
  await reporter.clickAndAwaitWindow(requiredSlot(reporter, SKIP_DETAILS, "details menu").slot);
}

async function confirmReport(reporter: TestBot): Promise<ReportOutcome> {
  const confirm = requiredSlot(reporter, CONFIRM_REPORT, "confirm menu");
  const confirmedAfter = reporter.lastSeq;
  await reporter.clickSlot(confirm.slot);
  const message = await reporter.awaitMessage(REPORT_TICKET_ID, TICKET_ID_TIMEOUT_MS, confirmedAfter);
  const ticketId = REPORT_TICKET_ID.exec(message.text)?.[1];
  if (ticketId === undefined) throw new Error(`no ticket id in "${message.text}"`);
  return { ticketId, confirmedAfter };
}

export async function reportThroughMenus(reporter: TestBot, target: string): Promise<ReportOutcome> {
  await openConfirmMenu(reporter, target);
  return confirmReport(reporter);
}

export async function reportOfferingVoice(reporter: TestBot, target: string): Promise<VoiceReportOutcome> {
  await openConfirmMenu(reporter, target);
  const voice = await reporter.slotWithin(ATTACH_VOICE, VOICE_OFFER_MS);
  if (voice !== null) await reporter.clickUntilShown(voice.slot, VOICE_WILL_BE_CAPTURED);
  return { ...(await confirmReport(reporter)), voiceOffered: voice !== null };
}
