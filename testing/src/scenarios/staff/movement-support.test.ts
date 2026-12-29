import assert from "node:assert/strict";
import test from "node:test";
import type { BotStatus } from "../../lib/bot/bot";
import { HELD_WITHIN_BLOCKS, probeRelease, type Walker } from "./movement-support";

interface Walk {
  blocks: number;
  switches?: number;
  leaves?: boolean;
}

class ScriptedWalker implements Walker {
  readonly username = "Steve";
  readonly walkedMs: number[] = [];
  connected = true;
  serverSwitches = 0;
  private x = 0;
  private readonly walks: Walk[];

  constructor(...walks: Walk[]) {
    this.walks = walks;
  }

  status(): BotStatus {
    return {
      username: this.username,
      connected: this.connected,
      health: 20,
      food: 20,
      gameMode: "survival",
      position: this.connected ? { x: this.x, y: 64, z: 0 } : null,
      serverSwitches: this.serverSwitches,
      kickReason: null,
      kickReasonStyled: null,
      disconnectReason: null,
    };
  }

  async wander(durationMs: number): Promise<void> {
    this.walkedMs.push(durationMs);
    const walk = this.walks.shift();
    if (walk === undefined) throw new Error("the player walked more often than scripted");
    this.x += walk.blocks;
    this.serverSwitches += walk.switches ?? 0;
    if (walk.leaves === true) this.connected = false;
    return Promise.resolve();
  }
}

await test("a released player is recognized after the first short walk", async () => {
  const walker = new ScriptedWalker({ blocks: 3.5 });
  const probe = await probeRelease(walker);
  assert.equal(probe.moved, 3.5);
  assert.equal(walker.walkedMs.length, 1);
});

await test("a player who did not move in the short walk gets the full walk, and stays held when that does not move them either", async () => {
  const blocked = new ScriptedWalker({ blocks: 0 }, { blocks: 2 });
  const held = new ScriptedWalker({ blocks: 0.06 }, { blocks: 0 });
  const [afterWall, stillHeld] = await Promise.all([probeRelease(blocked), probeRelease(held)]);
  assert.equal(afterWall.moved, 2);
  assert.ok((stillHeld.moved ?? 1) <= HELD_WITHIN_BLOCKS);
  const [turn, walk] = held.walkedMs;
  assert.ok(turn !== undefined && walk !== undefined && walk > turn);
});

await test("a switch of servers in either walk is kept, and a player who left is not asked to walk again", async () => {
  const first = new ScriptedWalker({ blocks: 0, switches: 1 });
  const second = new ScriptedWalker({ blocks: 0 }, { blocks: 0, switches: 1 });
  const gone = new ScriptedWalker({ blocks: 0, leaves: true });
  const [inFirst, inSecond, left] = await Promise.all([probeRelease(first), probeRelease(second), probeRelease(gone)]);
  assert.equal(inFirst.switchedServers, true);
  assert.equal(first.walkedMs.length, 1);
  assert.equal(inSecond.switchedServers, true);
  assert.equal(left.moved, null);
  assert.equal(gone.walkedMs.length, 1);
});
