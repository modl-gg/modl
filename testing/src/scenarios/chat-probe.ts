import type { TestBot } from "../lib/bots/bot";
import { PlayerNotices } from "../lib/contract";
import type { ScenarioContext } from "./framework";

export type ChatOutcome = "delivered" | "refused" | "unanswered";

const ANSWER_TIMEOUT_MS = 3000;
const FENCE_TIMEOUT_MS = 5000;
const POLL_MS = 100;
const REORDER_GRACE_MS = 300;
const PROBE_INTERVAL_MS = 1000;

function received(bot: TestBot, since: number, text: string): boolean {
  return bot.messagesSince(since).some((message) => message.text.includes(text));
}

export function toldMuted(lines: readonly string[]): boolean {
  return lines.some((line) => PlayerNotices.muted.test(line) && !PlayerNotices.voiceMuted.test(line));
}

async function observerChatArrives(t: ScenarioContext, observer: TestBot, since: number, fence: string): Promise<void> {
  observer.chat(fence);
  const deadline = Date.now() + FENCE_TIMEOUT_MS;
  while (!received(observer, since, fence)) {
    t.require(Date.now() < deadline, `the chat of ${observer.username} never arrived, so silence proves nothing about the muted player`);
    await t.sleep(POLL_MS);
  }
  await t.sleep(REORDER_GRACE_MS);
}

export async function probeChat(t: ScenarioContext, speaker: TestBot, observer: TestBot): Promise<ChatOutcome> {
  const id = Date.now().toString(36);
  const marker = `probe-${id}`;
  const observerSince = observer.lastSeq;
  const speakerSince = speaker.lastSeq;
  speaker.chat(marker);
  const deadline = Date.now() + ANSWER_TIMEOUT_MS;
  while (Date.now() < deadline) {
    if (received(observer, observerSince, marker)) return "delivered";
    if (toldMuted(speaker.messagesSince(speakerSince).map((message) => message.text))) {
      await observerChatArrives(t, observer, observerSince, `fence-${id}`);
      return received(observer, observerSince, marker) ? "delivered" : "refused";
    }
    await t.sleep(POLL_MS);
  }
  return "unanswered";
}

export async function chatSettlesTo(t: ScenarioContext, speaker: TestBot, observer: TestBot, wanted: ChatOutcome, timeoutMs: number): Promise<boolean> {
  const deadline = Date.now() + timeoutMs;
  for (;;) {
    if ((await probeChat(t, speaker, observer)) === wanted) return true;
    const left = deadline - Date.now();
    if (left <= 0) return false;
    await t.sleep(Math.min(PROBE_INTERVAL_MS, left));
  }
}
