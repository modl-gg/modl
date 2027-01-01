import { ConsoleCommands, ConsolePatterns, PlayerNotices, punishmentIssued, UpdateMessages } from "../../lib/contract/contract";
import { PostgresSidecar } from "../../lib/docker/postgres-sidecar";
import { sleep } from "../../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectJoinRefused } from "../join-support";
import { CLEANUP_OPTIONS, leaveOnBuiltIn, MOVE_TIMEOUT_MS, moveTo, postgresConnection, PULL_TIMEOUT_MS, SIDECAR_TIMEOUT_MS } from "../panel/database-move";
import { ownerSession } from "../session-support";
import { ONE_SHOT_TIMEOUT_MS, RESTART_MS, setLoopback, SILENCE_NOTICED_MS } from "./panel-self-restart";
import { withRecovery } from "./recovery";

const FROZEN_AFTER_NOTICE_MS = 50_000;

export const panelStuckRestart = defineScenario({
  name: "panel-stuck-restart",
  description: "a built-in panel that stops answering while its database is frozen is still replaced: the new panel waits for the database and starts by itself once it answers",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    const log = t.env.log(t.coreServer);
    const banned = t.playerName("StBan");
    try {
      await t.step("the PostgreSQL image is present", async () => PostgresSidecar.pull(), { timeoutMs: PULL_TIMEOUT_MS });
      const postgres = await t.step("the panel runs on PostgreSQL", async () => {
        const started = await PostgresSidecar.start(t.env.state.project);
        await ownerSession(t);
        await moveTo(t, postgresConnection(started.connection), "PostgreSQL");
        return started;
      }, { timeoutMs: SIDECAR_TIMEOUT_MS + MOVE_TIMEOUT_MS });
      await t.step("a player is banned", async () => {
        const kicked = (await t.bot(banned)).awaitDisconnect(30_000);
        await t.consoleExpect(ConsoleCommands.ban(banned, "harness stuck ban"), punishmentIssued("ban", banned));
        t.expectMatch("the player is banned", await kicked, PlayerNotices.banned);
      });
      const since = await log.mark();

      const reachable = {
        step: "the database and the panel are reachable again",
        restore: async () => {
          await postgres.thaw();
          await setLoopback(t, "up");
        },
        timeoutMs: ONE_SHOT_TIMEOUT_MS,
      };
      await withRecovery(t, reachable, async (recovery) => {
        await t.step("the panel is replaced although its database is frozen", async () => {
          await postgres.freeze();
          await setLoopback(t, "down");
          await log.waitFor(ConsolePatterns.panelSilent, { since, timeoutMs: SILENCE_NOTICED_MS });
          await setLoopback(t, "up");
          await sleep(FROZEN_AFTER_NOTICE_MS);
          await postgres.thaw();
          recovery.recovered = true;
          t.evidence("restarted", (await log.waitFor(UpdateMessages.restarted, { since, timeoutMs: RESTART_MS })).text);
          await t.env.waitForPanel();
        }, { timeoutMs: SILENCE_NOTICED_MS + FROZEN_AFTER_NOTICE_MS + RESTART_MS, allowConsoleErrors: true });
      });

      await t.step("the Minecraft server was never restarted and logins are checked again", async () => {
        t.check("the server is still running", await t.env.isRunning(t.coreServer));
        await expectJoinRefused(t, banned, PlayerNotices.banned);
        const bot = await t.bot(t.playerName("StOk"));
        t.check("a clean player joins", bot.connected);
      });
    } finally {
      try {
        await t.step("the panel is left on the built-in database", async () => leaveOnBuiltIn(t), CLEANUP_OPTIONS);
      } finally {
        await PostgresSidecar.stop(t.env.state.project);
      }
    }
  },
});
