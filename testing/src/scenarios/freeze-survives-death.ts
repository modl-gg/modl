import type { TestBot } from "../lib/bots/bot";
import { StaffMessages } from "../lib/contract";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { awaitPosition, HELD_WITHIN_BLOCKS, measuredMovement, probeMovement, toggleFreeze } from "./movement-support";
import { memberNames } from "./network-support";

const AWAY_FROM_SPAWN_BLOCKS = 200;
const RESPAWNED_WITHIN_BLOCKS = 100;
const RESPAWN_TIMEOUT_MS = 15_000;
const POLL_MS = 100;

interface Place {
  x: number;
  y: number;
  z: number;
}

function distance(from: Place, to: Place): number {
  return Math.hypot(to.x - from.x, to.z - from.z);
}

function placeOf(t: ScenarioContext, bot: TestBot): Place {
  const { position } = bot.status();
  t.require(position !== null, `${bot.username} has no position`);
  return position;
}

async function awaitRespawnNear(t: ScenarioContext, bot: TestBot, spawn: Place): Promise<Place> {
  const deadline = Date.now() + RESPAWN_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const { health, position } = bot.status();
    if (health !== null && health > 0 && position !== null && distance(position, spawn) <= RESPAWNED_WITHIN_BLOCKS) return position;
    await t.sleep(POLL_MS);
  }
  return t.fail(`${bot.username} did not respawn near ${JSON.stringify(spawn)} within ${String(RESPAWN_TIMEOUT_MS)}ms: ${JSON.stringify(bot.status())}`);
}

export const freezeSurvivesDeath = defineScenario({
  name: "freeze-survives-death",
  description: "a frozen player who dies is held at the place where they respawn, not pulled back to the place of death, and the next freeze toggle releases them",
  topologies: ["standalone", "network", "network-bungee"],
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const server = memberNames(t)[0] ?? t.coreServer;
    const name = t.playerName("FrzD");
    const target = await t.step("a target joins", async () => t.bot(name));

    const spawn = await t.step("the target is moved away from the spawn and frozen", async () => {
      const joinedAt = placeOf(t, target);
      const x = joinedAt.x + AWAY_FROM_SPAWN_BLOCKS;
      await t.env.console(server).rcon(`tp ${name} ${x.toFixed(1)} ${joinedAt.y.toFixed(1)} ${joinedAt.z.toFixed(1)}`);
      await awaitPosition(t, target, x, joinedAt.z);
      await toggleFreeze(t, target, StaffMessages.frozen);
      const probe = await probeMovement(target);
      t.check("the target cannot move while frozen", measuredMovement(t, probe, name) <= HELD_WITHIN_BLOCKS, probe);
      return joinedAt;
    }, { timeoutMs: 60_000 });

    await t.step("the target dies, respawns, and is held where they respawned", async () => {
      await t.env.console(server).rcon(`kill ${name}`);
      const respawnedAt = await awaitRespawnNear(t, target, spawn);
      const probe = await probeMovement(target);
      t.evidence("movement after the respawn", { spawn, respawnedAt, probe });
      t.check("the target cannot move after the respawn", measuredMovement(t, probe, name) <= HELD_WITHIN_BLOCKS, probe);
      t.check("the target stays where they respawned", distance(respawnedAt, placeOf(t, target)) <= HELD_WITHIN_BLOCKS, probe);
    }, { timeoutMs: 60_000 });

    await t.step("the next freeze toggle releases the target", async () => {
      await toggleFreeze(t, target, StaffMessages.unfrozen);
      const probe = await probeMovement(target);
      t.evidence("movement after the unfreeze", probe);
      t.check("the target can move again", measuredMovement(t, probe, name) > HELD_WITHIN_BLOCKS, probe);
    });
  },
});
