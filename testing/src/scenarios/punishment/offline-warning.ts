import type { TestBot } from "../../lib/bot/bot";
import { ConsoleCommands, PlayerNotices, warnSuccess } from "../../lib/contract/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { awaitNotificationsAcknowledged } from "./pending-notifications";
import { quitAndAwaitLeft } from "../join-support";
import { shownWarnings, warningReason } from "./warning-support";

const DELIVERY_TIMEOUT_MS = 20_000;
const QUIET_WINDOW_MS = 8000;
const OFFLINE_REASON = "harness offline warning";
const ONLINE_REASON = "harness online warning";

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
      await quitAndAwaitLeft(t, kept, returning);
    });

    await t.step("the console warns the two players while they are away", async () => {
      for (const name of [kept, returning]) await t.consoleExpect(ConsoleCommands.warn(name, OFFLINE_REASON), warnSuccess(name));
    });

    await t.step("the warning is shown when each of them joins", async () => {
      const bots = await Promise.all([kept, returning].map(async (name) => t.bot(name)));
      await Promise.all(bots.map(async (bot) => bot.awaitMessage(PlayerNotices.warned, DELIVERY_TIMEOUT_MS)));
      await awaitNotificationsAcknowledged(t, returning);
      await quitAndAwaitLeft(t, returning);
    }, { timeoutMs: 90_000 });

    const { stayed, rejoined } = await t.step("a warning given while the player who joined again is online is shown", async () => {
      const online = { stayed: await t.bot(kept), rejoined: await t.bot(returning) };
      await t.consoleExpect(ConsoleCommands.warn(returning, ONLINE_REASON), warnSuccess(returning));
      await online.rejoined.awaitMessage(warningReason(ONLINE_REASON), DELIVERY_TIMEOUT_MS);
      return online;
    }, { timeoutMs: 60_000 });

    await t.step("neither warning is shown again, neither while playing nor on the next join", async () => {
      await t.sleep(QUIET_WINDOW_MS);
      checkOnlyWarning(t, "the player who stayed", stayed, OFFLINE_REASON);
      checkOnlyWarning(t, "the player who joined again", rejoined, ONLINE_REASON);
    });
  },
});

function checkOnlyWarning(t: ScenarioContext, who: string, bot: TestBot, reason: string): void {
  const shown = shownWarnings(bot, 0, reason);
  t.evidence(`warnings of ${who} since the join`, shown.texts);
  t.check(`${who} sees one warning since the join, "${reason}"`, shown.notices === 1 && shown.withReason === 1, shown);
  t.check(`${who} is still online`, bot.connected);
}
