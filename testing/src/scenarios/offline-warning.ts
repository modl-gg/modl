import { ConsoleCommands, PlayerNotices, warnSuccess } from "../lib/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

const DISCONNECT_SETTLE_MS = 2000;
const DELIVERY_TIMEOUT_MS = 20_000;
const QUIET_WINDOW_MS = 8000;

export const offlineWarning = defineScenario({
  name: "offline-warning",
  description: "a warning given while the player is away is shown once when they join, never again, and a warning given while they play is shown once",
  topologies: ["standalone", "network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const name = t.playerName("Warn");

    await t.step("the player joins once and leaves", async () => {
      await t.bot(name);
      t.quitBot(name);
      await t.sleep(DISCONNECT_SETTLE_MS);
    });

    await t.step("the console warns the player while they are away", async () => {
      await t.consoleExpect(ConsoleCommands.warn(name, "harness offline warning"), warnSuccess(name));
    });

    await t.step("the warning is shown once when the player joins", async () => {
      const bot = await t.bot(name);
      await bot.awaitMessage(PlayerNotices.warned, DELIVERY_TIMEOUT_MS);
      await t.sleep(QUIET_WINDOW_MS);
      const shown = bot.messagesSince(0).filter((message) => PlayerNotices.warned.test(message.text));
      t.evidence("warnings after joining", shown.map((message) => message.text));
      t.check("the warning is shown exactly once", shown.length === 1, shown.length);
      t.quitBot(name);
      await t.sleep(DISCONNECT_SETTLE_MS);
    }, { timeoutMs: 60_000 });

    const rejoined = await t.step("the warning is not shown again on the next join", async () => {
      const bot = await t.bot(name);
      await t.sleep(QUIET_WINDOW_MS);
      const shown = bot.messagesSince(0).filter((message) => PlayerNotices.warned.test(message.text));
      t.evidence("warnings on the next join", shown.map((message) => message.text));
      t.check("no warning is shown on the next join", shown.length === 0, shown.length);
      return bot;
    }, { timeoutMs: 60_000 });

    await t.step("a warning given while the player is online is shown once", async () => {
      const since = rejoined.lastSeq;
      await t.consoleExpect(ConsoleCommands.warn(name, "harness online warning"), warnSuccess(name));
      await rejoined.awaitMessage(PlayerNotices.warned, DELIVERY_TIMEOUT_MS, since);
      await t.sleep(QUIET_WINDOW_MS);
      const shown = rejoined.messagesSince(since).filter((message) => PlayerNotices.warned.test(message.text));
      t.evidence("warnings while online", shown.map((message) => message.text));
      t.check("the online warning is shown exactly once", shown.length === 1, shown.length);
    }, { timeoutMs: 60_000 });
  },
});
