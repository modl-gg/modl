import type { TestBot } from "../../lib/bot/bot";
import { ConsoleCommands, PlayerNotices, warnSuccess } from "../../lib/contract/contract";
import { escapeRegExp } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";

const FENCE_TIMEOUT_MS = 10_000;
const REORDER_GRACE_MS = 750;

export interface ShownWarnings {
  notices: number;
  withReason: number;
  texts: string[];
}

type MessageHistory = Pick<TestBot, "messagesSince">;

export function warningReason(reason: string): RegExp {
  return new RegExp(`Reason: ${escapeRegExp(reason)}`);
}

export function shownWarnings(bot: MessageHistory, since: number, reason: string): ShownWarnings {
  const texts = bot.messagesSince(since).map((message) => message.text);
  const withReason = warningReason(reason);
  return {
    notices: texts.filter((text) => PlayerNotices.warned.test(text)).length,
    withReason: texts.filter((text) => withReason.test(text)).length,
    texts: texts.filter((text) => PlayerNotices.warned.test(text) || text.includes("Reason: ")),
  };
}

export async function awaitWarningFence(t: ScenarioContext, bot: TestBot): Promise<void> {
  const reason = `fence ${Date.now().toString(36)}`;
  const since = bot.lastSeq;
  await t.consoleExpect(ConsoleCommands.warn(bot.username, reason), warnSuccess(bot.username));
  await bot.awaitMessage(warningReason(reason), FENCE_TIMEOUT_MS, since);
  await t.sleep(REORDER_GRACE_MS);
}
