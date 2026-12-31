import assert from "node:assert/strict";
import test from "node:test";
import { sceneWorthFilming } from "./scene";
import type { FighterTrack } from "./track";

const LEFT_HURTS = [3500, 6500];
const RIGHT_HURTS = [2000, 5000, 8000];
const LANDED_AFTER_MS = 500;

function fighter(name: string, side: 1 | -1, hurts: readonly number[], diedAt: number | null, push: number): FighterTrack {
  const at = (timeMs: number, back: number, lift: number) => ({ timeMs, x: side * (1.5 + back), y: 64 + lift, z: 0, yaw: 0, pitch: 0 });
  const samples = hurts.flatMap((hurt) => [at(hurt, 0, 0), at(hurt + LANDED_AFTER_MS / 2, push / 2, push / 2), at(hurt + LANDED_AFTER_MS, push, 0), at(hurt + 2 * LANDED_AFTER_MS, 0, 0)]);
  return { entityId: side, name, hurts: [...hurts], diedAt, samples: [at(0, 0, 0), ...samples] };
}

await test("a close duel with knockback is filmed", () => {
  assert.ok(sceneWorthFilming([fighter("left", -1, LEFT_HURTS, null, 1.5), fighter("right", 1, RIGHT_HURTS, 8000, 1.5)]) !== null);
});

await test("a close duel without knockback stops the recording", () => {
  const still = [fighter("left", -1, LEFT_HURTS, null, 0), fighter("right", 1, RIGHT_HURTS, 8000, 0)];
  assert.throws(() => sceneWorthFilming(still), /no hit pushed anyone back/);
});

await test("a duel whose killing blow came long after the last hit is only skipped", () => {
  assert.equal(sceneWorthFilming([fighter("left", -1, LEFT_HURTS, null, 1.5), fighter("right", 1, [2000, 5000, 20_000], 20_000, 1.5)]), null);
  assert.equal(sceneWorthFilming([]), null);
});
