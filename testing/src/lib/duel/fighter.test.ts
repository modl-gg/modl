import assert from "node:assert/strict";
import test from "node:test";
import type { Look, Point } from "./aim";
import { Fighter, type Body } from "./fighter";
import { NO_KEYS, type Keys } from "./footwork";
import { PATIENT, PRESSING } from "./style";

const FULL_HEALTH = 20;
const MIDDLE: Point = { x: 0, y: 64, z: 0 };

class StandingBody implements Body {
  readonly feet: Point = { x: -3.75, y: 64, z: 0 };
  readonly eye: Point = { x: -3.75, y: 65.62, z: 0 };
  readonly onGround = true;
  readonly falling = false;
  readonly bumped = false;
  look: Look = { yaw: 0, pitch: 0 };
  health = FULL_HEALTH;
  keys: Keys = NO_KEYS;
  swings = 0;

  opponent(): Point {
    return { x: 3.75, y: 64, z: 0 };
  }

  turn(look: Look): void {
    this.look = look;
  }

  press(keys: Keys): void {
    this.keys = keys;
  }

  swing(): void {
    this.swings++;
  }

  strike(): void {
    this.swings++;
  }
}

function held({ keys }: StandingBody): string[] {
  return Object.entries(keys).filter(([, pressed]) => pressed === true).map(([key]) => key);
}

await test("an unhurt fighter runs in as soon as its start delay is over, and a hurt one lets go for a moment", () => {
  for (const style of [PRESSING, PATIENT]) {
    const body = new StandingBody();
    const fighter = new Fighter(body, MIDDLE, style, () => 0.5);
    for (let tick = 0; tick < style.startTicks; tick++) fighter.tick();
    assert.ok(held(body).includes("forward"));
    body.health -= 6;
    const [shortest, longest] = style.staggerTicks;
    for (let tick = 0; tick < shortest; tick++) {
      fighter.tick();
      assert.ok(!held(body).some((key) => key !== "left" && key !== "right"));
    }
    for (let tick = shortest; tick <= longest; tick++) fighter.tick();
    assert.ok(held(body).includes("forward"));
  }
});
