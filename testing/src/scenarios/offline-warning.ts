import type { TestBot } from "../lib/bots/bot";
import { ConsoleCommands, PlayerNotices, warnSuccess } from "../lib/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { awaitNotificationsAcknowledged } from "./pending-notifications";
import { quitAndAwaitLeft } from "./join-support";

const DELIVERY_TIMEOUT_MS = 20_000;
const QUIET_WINDOW_MS = 8000;

export const offlineWarning = defineScenario({
  name: "offline-warning",
  description: "a warning given while the player is away is shown once when they join, never again, and a warning given while they play is shown once",
  topologies: ["standalone", "network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const kept = t.playerName("WarnA");
    const returning = t.playerName("WarnB");

    await t.step("two players join and leave", async () => {
      await Promise.all([kept, returning].map(async (name) => t.bot(name)));
      for (const name of [kept, returning]) await quitAndAwaitLeft(t, name);
    });

    await t.step("the console warns the two players while they are away", async () => {
      for (const name of [kept, returning]) await t.consoleExpect(ConsoleCommands.warn(name, "harness offline warning"), warnSuccess(name));
    });

    await t.step("the warning is shown when each of them joins", async () => {
      const bots = await Promise.all([kept, returning].map(async (name) => t.bot(name)));
      await Promise.all(bots.map(async (bot) => bot.awaitMessage(PlayerNotices.warned, DELIVERY_TIMEOUT_MS)));
      await awaitNotificationsAcknowledged(t, returning);
      await quitAndAwaitLeft(t, returning);
    }, { timeoutMs: 90_000 });

    const rejoined = await t.step("the warning is not shown again, neither while playing nor on the next join", async () => {
      const stayed = await t.bot(kept);
      const bot = await t.bot(returning);
      await t.sleep(QUIET_WINDOW_MS);
      checkWarnings(t, "the player who stayed", stayed, 0, 1);
      checkWarnings(t, "the player who joined again", bot, 0, 0);
      return bot;
    }, { timeoutMs: 60_000 });

    await t.step("a warning given while the player who joined again is online is shown once", async () => {
      const since = rejoined.lastSeq;
      await t.consoleExpect(ConsoleCommands.warn(returning, "harness online warning"), warnSuccess(returning));
      await rejoined.awaitMessage(PlayerNotices.warned, DELIVERY_TIMEOUT_MS, since);
      await t.sleep(QUIET_WINDOW_MS);
      checkWarnings(t, "the player who was warned while playing", rejoined, since, 1);
    }, { timeoutMs: 60_000 });
  },
});

function checkWarnings(t: ScenarioContext, who: string, bot: TestBot, since: number, expected: number): void {
  const shown = bot.messagesSince(since).filter((message) => PlayerNotices.warned.test(message.text)).map((message) => message.text);
  t.evidence(`warnings of ${who}`, shown);
  t.check(`${who} sees ${String(expected)} warnings`, shown.length === expected, shown.length);
}
