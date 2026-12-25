import assert from "node:assert/strict";
import test from "node:test";
import { achievedPerSecond, dueAtMs, nextOnPace, steadyPace, type Pace } from "./steady-pace";

const PACE: Pace = { perSecond: 20, durationMs: 600_000, maxCatchUpMs: 2000 };

await test("line n is due n intervals after the start", () => {
  assert.equal(dueAtMs(0, PACE), 0);
  assert.equal(dueAtMs(1, PACE), 50);
  assert.equal(dueAtMs(1200, PACE), 60_000);
});

await test("a short delay is caught up line by line", () => {
  assert.equal(nextOnPace(101, 5000, PACE), 101);
  assert.equal(nextOnPace(101, 7000, PACE), 101);
});

await test("lines more than two seconds late are skipped", () => {
  assert.equal(nextOnPace(101, 12_000, PACE), 200);
  assert.equal(dueAtMs(nextOnPace(101, 12_000, PACE), PACE), 10_000);
});

await test("skipped lines and an overrun lower the achieved rate", () => {
  assert.equal(achievedPerSecond(12_000, 599_950, PACE), 20);
  assert.equal(achievedPerSecond(11_399, 599_950, PACE) < 19, true);
  assert.equal(achievedPerSecond(12_000, 660_000, PACE) < 19, true);
});

await test("the pace yields every index in order and ends with its duration", async () => {
  const seen: number[] = [];
  for await (const index of steadyPace({ perSecond: 200, durationMs: 50, maxCatchUpMs: 60_000 })) seen.push(index);
  assert.deepEqual(seen, [0, 1, 2, 3, 4, 5, 6, 7, 8, 9]);
});
