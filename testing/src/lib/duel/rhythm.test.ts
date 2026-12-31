import assert from "node:assert/strict";
import test from "node:test";
import type { Random } from "./chance";
import { Footwork, type Footing, type Keys } from "./footwork";
import { PATIENT, PRESSING, type DuelStyle } from "./style";
import { Sword, SWORD_RECHARGE_TICKS } from "./sword";

const TICKS = 400;
const CLOSE: Footing = { distance: 2.9, swingIn: 0, landedHit: false, staggered: false, towardsMiddle: null, roomBehind: true };

function seeded(seed: number): Random {
  let state = seed;
  return () => {
    state = (state * 48271) % 2147483647;
    return state / 2147483647;
  };
}

function pauses({ sword: style }: DuelStyle, random: Random): number[] {
  const sword = new Sword(style, random);
  return Array.from({ length: 200 }, () => {
    sword.swung();
    return sword.ticksLeft;
  });
}

function pressesOf(style: DuelStyle, random: Random, held: (keys: Keys) => boolean): number[] {
  const feet = new Footwork(style.feet, random);
  const lengths: number[] = [];
  let length = 0;
  for (let tick = 0; tick < TICKS; tick++) {
    if (held(feet.step(CLOSE))) length++;
    else if (length > 0) {
      lengths.push(length);
      length = 0;
    }
  }
  return lengths;
}

await test("swings wait for the sword, come at uneven times, and are rushed only now and then", () => {
  for (const style of [PRESSING, PATIENT]) {
    const waits = pauses(style, seeded(7));
    const rushed = waits.filter((wait) => wait < SWORD_RECHARGE_TICKS).length;
    assert.ok(new Set(waits).size >= 4);
    assert.ok(rushed < waits.length / 4, `${String(rushed)} rushed swings`);
    assert.ok(Math.min(...waits) >= SWORD_RECHARGE_TICKS - 3);
  }
});

await test("strafing lasts uneven stretches, never a flicker", () => {
  for (const style of [PRESSING, PATIENT]) {
    const lengths = pressesOf(style, seeded(11), ({ left }) => left);
    assert.ok(new Set(lengths).size >= 3);
    assert.ok(Math.min(...lengths) >= style.feet.strafeTicks[0]);
  }
});

await test("a fighter closes a long gap at a straight sprint and never holds opposite keys", () => {
  const feet = new Footwork(PRESSING.feet, seeded(3));
  for (let tick = 0; tick < TICKS; tick++) {
    const keys = feet.step({ ...CLOSE, distance: tick % 40 < 20 ? 7 : 1.2, landedHit: tick % 13 === 0 });
    assert.ok(!(keys.left && keys.right) && !(keys.forward && keys.back));
  }
  const chasing = new Footwork(PRESSING.feet, seeded(3)).step({ ...CLOSE, distance: 7 });
  assert.deepEqual(chasing, { forward: true, back: false, left: false, right: false, sprint: true });
});

await test("near the edge of the ring a fighter strafes back towards the middle", () => {
  const keys = new Footwork(PATIENT.feet, seeded(5)).step({ ...CLOSE, towardsMiddle: "right" });
  assert.ok(keys.right && !keys.left);
});
