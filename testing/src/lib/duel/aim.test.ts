import assert from "node:assert/strict";
import test from "node:test";
import { Hand, hitDistance, lookAt, lookError, TICK_SECONDS, type Look } from "./aim";
import { PATIENT, PRESSING } from "./style";

const EYE = { x: 0, y: 65.62, z: 0 };
const AHEAD: Look = { yaw: 0, pitch: 0 };

function turnsUntilSettled(hand: Hand, from: Look, to: Look): Look[] {
  const looks = [from];
  for (let look = from; looks.length < 60 && lookError(look, to) > 0.02; looks.push(look)) look = hand.turn(look, to);
  return looks;
}

await test("looking at a point follows Minecraft's angles: yaw 0 faces north and pitch rises upward", () => {
  assert.equal(lookAt(EYE, { x: 0, y: 65.62, z: -5 }).yaw, -0);
  assert.equal(lookAt(EYE, { x: -5, y: 65.62, z: 0 }).yaw, Math.PI / 2);
  assert.ok(lookAt(EYE, { x: 0, y: 70, z: -5 }).pitch > 0);
});

await test("a hand never snaps: a half turn takes a human time and no tick turns faster than the style allows", () => {
  for (const { hand } of [PRESSING, PATIENT]) {
    const looks = turnsUntilSettled(new Hand(hand), AHEAD, { yaw: 2.5, pitch: -0.3 });
    const seconds = looks.length * TICK_SECONDS;
    assert.ok(seconds > 0.4 && seconds < 1.5, `settled after ${seconds.toFixed(2)} s`);
    for (const [index, look] of looks.entries()) {
      const before = looks[index - 1];
      if (before !== undefined) assert.ok(Math.abs(look.yaw - before.yaw) <= hand.fastestTurn * TICK_SECONDS + 1e-9);
    }
  }
});

await test("a hand takes the short way across the back of the head", () => {
  const next = new Hand(PRESSING.hand).turn({ yaw: 3, pitch: 0 }, { yaw: -3, pitch: 0 });
  assert.ok(next.yaw > 3);
});

await test("a look reaches the front of the body it points at, and passes beside a body that stepped away", () => {
  const feet = { x: 0, y: 64, z: -3 };
  const distance = hitDistance(EYE, AHEAD, feet);
  assert.ok(distance !== null && Math.abs(distance - 2.7) < 1e-9);
  assert.equal(hitDistance(EYE, AHEAD, { ...feet, x: 1 }), null);
  assert.equal(hitDistance(EYE, AHEAD, { ...feet, z: 3 }), null);
});
