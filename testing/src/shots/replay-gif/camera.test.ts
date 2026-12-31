import assert from "node:assert/strict";
import test from "node:test";
import { bestSpot, CameraOperator, eyeOf, showsBothFighters, turnBetween, viewTowards } from "./camera";
import type { FighterTrack } from "./track";

const CLIP = { startMs: 0, endMs: 4000 };

function standing(name: string, x: number, z: number): FighterTrack {
  const at = (timeMs: number) => ({ timeMs, x, y: 64, z, yaw: 0, pitch: 0 });
  return { entityId: 1, name, hurts: [], diedAt: null, samples: [at(CLIP.startMs), at(CLIP.endMs)] };
}

void test("the camera stands where both fighters are apart and in view", () => {
  const tracks = [standing("left", -1.5, 0), standing("right", 1.5, 0)];
  const spot = bestSpot(tracks, CLIP);
  assert.ok(spot !== null);
  const [left, right] = tracks.map((track) => viewTowards(spot, eyeOf(track, 0)));
  assert.ok(left !== undefined && right !== undefined);
  assert.ok(Math.abs(turnBetween(left.yaw, right.yaw)) > 20);
  assert.ok(left.distance > 3 && right.distance > 3);
});

void test("the camera stays still while the fighters stay near the middle, and follows once they leave it", () => {
  const near = viewTowards({ x: 0, y: 66, z: -6 }, { x: 0, y: 65, z: 0 });
  const pose = { at: { x: 0, y: 66, z: -6 }, yaw: near.yaw, pitch: near.pitch };
  const still = new CameraOperator(pose, [standing("near", 0.3, 0)]);
  const follows = new CameraOperator(pose, [standing("gone", 5, 0)]);
  let last = pose.yaw;
  for (let timeMs = 0; timeMs < CLIP.endMs; timeMs += 50) {
    assert.ok(Math.abs(turnBetween(still.tick(timeMs).yaw, pose.yaw)) < 0.001);
    last = follows.tick(timeMs).yaw;
  }
  assert.ok(Math.abs(turnBetween(last, viewTowards(pose.at, { x: 5, y: 65, z: 0 }).yaw)) < 5);
});

void test("a spot behind one fighter, or right next to one, does not show both", () => {
  const tracks = [standing("left", -1.5, 0), standing("right", 1.5, 0)];
  assert.ok(showsBothFighters({ x: 0, y: 66, z: 6 }, tracks, CLIP));
  assert.ok(!showsBothFighters({ x: -7, y: 66, z: 0 }, tracks, CLIP));
  assert.ok(!showsBothFighters({ x: -1.5, y: 66, z: 2 }, tracks, CLIP));
});

void test("no spot is good enough when the fighters are too far apart to fit in one picture", () => {
  assert.equal(bestSpot([standing("left", -12, 0), standing("right", 12, 0)], CLIP), null);
});
