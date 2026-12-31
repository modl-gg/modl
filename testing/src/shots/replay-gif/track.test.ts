import assert from "node:assert/strict";
import test from "node:test";
import { sampleAt } from "./track";

void test("a turn across south goes the short way round", () => {
  const samples = [{ timeMs: 0, x: 0, y: 64, z: 0, yaw: 170, pitch: 0 }, { timeMs: 100, x: 2, y: 64, z: 0, yaw: -170, pitch: 0 }];
  const { x, yaw } = sampleAt({ entityId: 1, name: "one", hurts: [], diedAt: null, samples }, 50);
  assert.equal(x, 1);
  assert.ok(Math.abs(yaw - 180) < 0.001);
});
