import { ConsoleCommands, StaffMessages } from "../lib/contract";
import type { TestBot } from "../lib/bots/bot";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { awaitMembersOnHub, measuredMovement, memberNames, probeMovement } from "./support";

const HELD_WITHIN_BLOCKS = 0.2;
const RELEASE_TIMEOUT_MS = 200_000;

async function awaitRelease(t: ScenarioContext, bot: TestBot): Promise<number | null> {
  const startedAt = Date.now();
  while (Date.now() - startedAt < RELEASE_TIMEOUT_MS) {
    const probe = await probeMovement(bot);
    if (measuredMovement(t, probe, bot.username) > HELD_WITHIN_BLOCKS) return Date.now() - startedAt;
  }
  return null;
}

async function toggleFreeze(t: ScenarioContext, bot: TestBot, answer: RegExp): Promise<number> {
  const since = bot.lastSeq;
  await t.consoleRun(ConsoleCommands.freeze(bot.username), { server: t.coreServer, settleMs: 1500, timeoutMs: 10_000 });
  await bot.awaitMessage(answer, 10_000, since);
  const probe = await probeMovement(bot);
  t.evidence("movement after the freeze toggle", probe);
  return measuredMovement(t, probe, bot.username);
}

export const proxyRestartReleasesFreeze = defineScenario({
  name: "proxy-restart-releases-freeze",
  description: "a restart of the proxy alone releases a frozen player on the servers behind it, which kept running, and the restarted proxy can freeze and release them again",
  topologies: ["network", "network-bungee"],
  coverage: COVERAGE.oneTopology,
  async run(t: ScenarioContext) {
    const name = t.playerName("FrzP");

    await t.step("the proxy console freezes a player", async () => {
      const target = await t.bot(name);
      t.check("the player cannot move while frozen", (await toggleFreeze(t, target, StaffMessages.frozen)) <= HELD_WITHIN_BLOCKS);
    });

    await t.step(
      `${t.coreServer} restarts while the servers behind it keep running`,
      async () => {
        t.evidence("restart", await t.restart(t.coreServer));
        t.evidence("servers behind the proxy linked again", await awaitMembersOnHub(t, memberNames(t)));
      },
      { timeoutMs: 420_000, allowConsoleErrors: true },
    );

    const rejoined = await t.step("the player joins again", async () => t.bot(name));

    await t.step(
      "the freeze from before the restart ends",
      async () => {
        const releasedAfterMs = await awaitRelease(t, rejoined);
        t.evidence("released after", { releasedAfterMs });
        t.check("the player can move again", releasedAfterMs !== null, { releasedAfterMs, timeoutMs: RELEASE_TIMEOUT_MS });
      },
      { timeoutMs: RELEASE_TIMEOUT_MS + 30_000 },
    );

    await t.step("the restarted proxy freezes and releases the player", async () => {
      t.check("the player cannot move after the new freeze", (await toggleFreeze(t, rejoined, StaffMessages.frozen)) <= HELD_WITHIN_BLOCKS);
      t.check("the player can move after the release", (await toggleFreeze(t, rejoined, StaffMessages.unfrozen)) > HELD_WITHIN_BLOCKS);
    }, { timeoutMs: 60_000 });
  },
});
