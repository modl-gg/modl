import { EXPECTED_MODL_LINES, isModlEntry } from "../lib/console-policy";
import { ConsolePatterns, PlayerNotices } from "../lib/contract";
import { entryText } from "../lib/log-entries";
import type { LogMark } from "../lib/logs";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { expectJoinRefused } from "./support";

const BACKEND = "backend";
const PAPER = "paper";

interface Outage {
  over: boolean;
}

async function unexpectedModlLines(t: ScenarioContext, since: LogMark): Promise<string[]> {
  const entries = await t.env.entries(PAPER, since);
  return entries
    .filter((entry) => isModlEntry(entry))
    .map((entry) => entryText(entry))
    .filter((text) => !EXPECTED_MODL_LINES.some((rule) => rule.pattern.test(text)));
}

async function outageAndRecovery(t: ScenarioContext, outage: Outage): Promise<void> {
  const log = t.env.log(PAPER);
  const since = await log.mark();

  await t.step(
    "the running server announces the lost modl server once",
    async () => {
      t.evidence("backend stop", await t.env.stopGracefully(BACKEND));
      const lost = await log.waitFor(ConsolePatterns.backendLinkLost, { since, timeoutMs: 120_000 });
      t.evidence("lost notice", lost.text);
    },
    { timeoutMs: 240_000, allowConsoleErrors: true },
  );

  await t.step(
    "logins are refused while the modl server is down",
    async () => {
      const reason = await expectJoinRefused(t, t.playerName("Out"), 20_000);
      t.evidence("refusal", reason);
      t.expectMatch("the refusal explains the connection problem", reason, PlayerNotices.connectionFailed);
    },
    { allowConsoleErrors: true },
  );

  await t.step(
    "the running server announces the modl server is back",
    async () => {
      await t.env.startExisting(BACKEND);
      await t.env.waitForPanel();
      outage.over = true;
      const restored = await log.waitFor(ConsolePatterns.backendLinkRestored, { since, timeoutMs: 180_000 });
      t.evidence("restored notice", restored.text);
    },
    { timeoutMs: 420_000, allowConsoleErrors: true },
  );

  await t.step("the outage printed only expected modl lines", async () => {
    const unexpected = await unexpectedModlLines(t, since);
    t.check("no unexpected modl lines", unexpected.length === 0, unexpected);
    const lostNotices = (await t.env.entries(PAPER, since)).map((entry) => entryText(entry)).filter((text) => ConsolePatterns.backendLinkLost.test(text));
    t.check("the lost notice is printed once", lostNotices.length === 1, lostNotices);
  });
}

export const remoteBackendOutage = defineScenario({
  name: "remote-backend-outage",
  description: "A running remote-mode server loses the modl server, says so once, refuses logins, and says when it is back",
  topologies: ["remote"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const outage: Outage = { over: false };
    try {
      await outageAndRecovery(t, outage);
    } finally {
      if (!outage.over) {
        await t.step(
          "the modl server is started again",
          async () => {
            await t.env.startExisting(BACKEND);
            await t.env.waitForPanel();
          },
          { timeoutMs: 420_000, allowConsoleErrors: true },
        );
      }
    }

    await t.step("players can join after recovery", async () => {
      const bot = await t.bot(t.playerName("Back"));
      t.check("the player joined", bot.connected);
    });
  },
});
