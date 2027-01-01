import { ConsoleCommands, PlayerNotices, punishmentIssued } from "../../lib/contract/contract";
import { liveHeapMegabytes, maxHeapMegabytes } from "../../lib/docker/jvm-heap";
import { PostgresSidecar } from "../../lib/docker/postgres-sidecar";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { CLEANUP_OPTIONS, leaveOnBuiltIn, MOVE_TIMEOUT_MS, moveTo, postgresConnection, PULL_TIMEOUT_MS, SIDECAR_TIMEOUT_MS } from "../panel/database-move";
import { ownerSession } from "../session-support";
import { Attack } from "./overload-attack";
import { DATABASE_HEALTH_FLOOD, withstand } from "./overload";

const SLOW_DATABASE_CPUS = 0.1;
const FULL_SPEED_CPUS = 2;

export const healthFlood = defineScenario({
  name: "health-flood",
  description: "thousands of database health checks against a slow PostgreSQL never keep login checks waiting",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  exclusive: "alone",
  restartsCoreFirst: true,
  async run(t: ScenarioContext) {
    const { container } = t.env.server(t.coreServer);
    const banned = t.playerName("HfBan");
    try {
      await t.step("the PostgreSQL image is present", async () => PostgresSidecar.pull(), { timeoutMs: PULL_TIMEOUT_MS });
      await t.step("the image of the attacker is present", async () => Attack.prepare(), { timeoutMs: PULL_TIMEOUT_MS });
      const postgres = await t.step("the panel runs on PostgreSQL", async () => {
        const started = await PostgresSidecar.start(t.env.state.project);
        await ownerSession(t);
        await moveTo(t, postgresConnection(started.connection), "PostgreSQL");
        return started;
      }, { timeoutMs: SIDECAR_TIMEOUT_MS + MOVE_TIMEOUT_MS });
      await t.step("a player is banned", async () => {
        const kicked = (await t.bot(banned)).awaitDisconnect(30_000);
        await t.consoleExpect(ConsoleCommands.ban(banned, "harness health ban"), punishmentIssued("ban", banned));
        t.expectMatch("the player is banned", await kicked, PlayerNotices.banned);
      });
      await postgres.slowDown(SLOW_DATABASE_CPUS);
      try {
        await withstand({
          t, attack: new Attack(t), banned, container, heapBefore: await liveHeapMegabytes(container), maxHeap: await maxHeapMegabytes(container),
        }, DATABASE_HEALTH_FLOOD);
      } finally {
        await postgres.slowDown(FULL_SPEED_CPUS);
      }
    } finally {
      try {
        await t.step("the panel is left on the built-in database", async () => leaveOnBuiltIn(t), CLEANUP_OPTIONS);
      } finally {
        await PostgresSidecar.stop(t.env.state.project);
      }
    }
  },
});
