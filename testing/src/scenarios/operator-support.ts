import type { ScenarioContext } from "./framework";

const MADE_OPERATOR = /Made \S+ a server operator|Opped \S+/i;
const REMOVED_WITHIN_MS = 5_000;

export function offlineListName(t: ScenarioContext, prefix: string): string {
  return t.playerName(prefix).toLowerCase();
}

export async function makeOperator(t: ScenarioContext, player: string): Promise<void> {
  await t.consoleExpect(`op ${player}`, MADE_OPERATOR);
}

export async function removeOperator(t: ScenarioContext, player: string): Promise<void> {
  await t.consoleRun(`deop ${player}`, { timeoutMs: REMOVED_WITHIN_MS });
}
