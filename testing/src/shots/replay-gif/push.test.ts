import assert from "node:assert/strict";
import test from "node:test";
import { everyHitPushes, pushes, requireKnockback } from "./push";
import type { FighterTrack } from "./track";

const CLIP = { startMs: 0, endMs: 3000 };
const HIT_MS = 1000;
const ATTACKER: FighterTrack = { entityId: 1, name: "attacker", hurts: [], diedAt: null, samples: [{ timeMs: 0, x: 0, y: 64, z: 0, yaw: 0, pitch: 0 }] };

function victim(back: number, lift: number, diedAt: number | null = null): FighterTrack {
  const at = (timeMs: number, x: number, y: number) => ({ timeMs, x, y: 64 + y, z: 0, yaw: 0, pitch: 0 });
  return { entityId: 2, name: "victim", hurts: [HIT_MS], diedAt, samples: [at(0, 2, 0), at(HIT_MS, 2, 0), at(1250, 2 + back / 2, lift), at(1500, 2 + back, 0)] };
}

await test("a hit that throws the victim back and up counts as knockback", () => {
  const felt = pushes([ATTACKER, victim(1.6, 0.9)], CLIP);
  assert.equal(felt.length, 1);
  assert.doesNotThrow(() => requireKnockback(felt));
  assert.ok(everyHitPushes(felt));
});

await test("a victim who stays put, only walks, or moves towards the attacker fails the take", () => {
  for (const [back, lift] of [[0, 0], [0.4, 0], [2, 0], [-1, 0.9]] as const) {
    assert.throws(() => requireKnockback(pushes([ATTACKER, victim(back, lift)], CLIP)), /no hit pushed anyone back/);
  }
  assert.ok(!everyHitPushes(pushes([ATTACKER, victim(0.2, 0.9)], CLIP)));
});

await test("the killing hit is left out, because a server ignores how a dead player moves", () => {
  assert.deepEqual(pushes([ATTACKER, victim(0, 0, HIT_MS + 20)], CLIP), []);
});
