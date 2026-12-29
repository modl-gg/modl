import type { TestBot } from "../../lib/bot/bot";
import { ConsoleCommands } from "../../lib/contract/contract";
import { sleep } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";

export const HELD_WITHIN_BLOCKS = 0.2;

export async function toggleFreeze(t: ScenarioContext, bot: TestBot, answer: RegExp): Promise<void> {
  const since = bot.lastSeq;
  const command = ConsoleCommands.freeze(bot.username);
  await t.env.console(t.coreServer).send(command);
  const told = await bot.awaitMessage(answer, 10_000, since);
  t.evidence(`console ${t.coreServer}: ${command}`, { told: told.text });
}

const POSITION_TIMEOUT_MS = 10_000;
const POSITION_TOLERANCE_BLOCKS = 1;

export async function awaitPosition(t: ScenarioContext, bot: TestBot, x: number, z: number): Promise<void> {
  const deadline = Date.now() + POSITION_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const at = bot.status().position;
    if (at !== null && Math.hypot(at.x - x, at.z - z) <= POSITION_TOLERANCE_BLOCKS) return;
    await sleep(100);
  }
  t.fail(`${bot.username} did not arrive at ${String(x)}, ${String(z)} within ${String(POSITION_TIMEOUT_MS)}ms (position: ${JSON.stringify(bot.status().position)})`);
}

export interface Place {
  x: number;
  y: number;
  z: number;
}

export function distance(from: Place, to: Place): number {
  return Math.hypot(to.x - from.x, to.z - from.z);
}

export interface MovementProbe {
  moved: number | null;
  from: Place | null;
  to: Place | null;
  switchedServers: boolean;
}

export type Walker = Pick<TestBot, "connected" | "serverSwitches" | "status" | "wander">;

const FULL_WALK_MS = 2000;
export const ONE_TURN_MS = 900;

export async function probeMovement(bot: Walker, walkMs = FULL_WALK_MS): Promise<MovementProbe> {
  await sleep(500);
  const switches = bot.serverSwitches;
  const from = bot.status().position;
  await bot.wander(walkMs);
  await sleep(500);
  const to = bot.status().position;
  const moved = from && to ? distance(from, to) : null;
  return { moved, from, to, switchedServers: bot.serverSwitches !== switches };
}

export async function probeRelease(bot: Walker): Promise<MovementProbe> {
  const switches = bot.serverSwitches;
  const turn = await probeMovement(bot, ONE_TURN_MS);
  const moved = turn.moved !== null && turn.moved > HELD_WITHIN_BLOCKS;
  if (moved || turn.switchedServers || !bot.connected) return turn;
  const walk = await probeMovement(bot);
  return { ...walk, switchedServers: bot.serverSwitches !== switches };
}

export function measuredMovement(t: ScenarioContext, probe: MovementProbe, who: string): number {
  t.require(!probe.switchedServers, `${who} switched servers during the walk, so its movement on one server could not be measured`);
  t.require(probe.moved !== null, `${who} had no position before or after the walk, so its movement could not be measured`);
  return probe.moved;
}
