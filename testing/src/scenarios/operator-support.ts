import type { ScenarioContext } from "./framework/framework";

const MADE_OPERATOR = /Made \S+ a server operator|Opped \S+/i;
const NOT_AN_OPERATOR = /no longer a server operator|De-opped|not an operator|Could not de-op/i;

export function offlineListName(t: ScenarioContext, prefix: string): string {
  return t.playerName(prefix).toLowerCase();
}

export async function makeOperator(t: ScenarioContext, player: string): Promise<void> {
  await t.consoleExpect(`op ${player}`, MADE_OPERATOR);
}

export async function removeOperator(t: ScenarioContext, player: string): Promise<void> {
  await t.step(`${player} is not a server operator any more`, async () => {
    await t.consoleExpect(`deop ${player}`, NOT_AN_OPERATOR);
  });
}
