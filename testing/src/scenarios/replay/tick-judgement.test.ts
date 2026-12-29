import assert from "node:assert/strict";
import test from "node:test";
import type { CpuLoad } from "../../lib/docker/host-cpu";
import { judgeTicks, type TickPass } from "./tick-judgement";

const ROUNDS = 14;
const OFF_MS = 12;
const WITHIN_MS = 14.5;
const OVER_MS = 14.6;

function pass(medianBusyMs: number, externalCores: number): TickPass {
  const load: CpuLoad = { hostCpus: 8, hostBusyCores: externalCores + 2, ownCores: 2, externalCores, throttledShare: 0, machine: null };
  return { medianBusyMs, roundCpu: Array.from({ length: ROUNDS }, () => load) };
}

const calm = (medianBusyMs: number): TickPass => pass(medianBusyMs, 0);
const busy = (medianBusyMs: number): TickPass => pass(medianBusyMs, 6);

await test("on a calm host a pass within the budget is measured as within it", () => {
  assert.deepEqual(judgeTicks(calm(OFF_MS), calm(WITHIN_MS)), { kind: "measured", budgetMs: 14.5, withinBudget: true, keepsTickRate: true });
});

await test("on a calm host a pass over the budget is measured as over it", () => {
  assert.deepEqual(judgeTicks(calm(OFF_MS), calm(OVER_MS)), { kind: "measured", budgetMs: 14.5, withinBudget: false, keepsTickRate: true });
});

await test("on a busy host a pass within the budget is inconclusive, whichever pass was disturbed", () => {
  assert.equal(judgeTicks(busy(OFF_MS), calm(WITHIN_MS)).kind, "inconclusive");
  assert.equal(judgeTicks(calm(OFF_MS), busy(WITHIN_MS)).kind, "inconclusive");
});

await test("on a busy host a pass over the budget is inconclusive, whichever pass was disturbed", () => {
  assert.equal(judgeTicks(busy(OFF_MS), calm(OVER_MS)).kind, "inconclusive");
  assert.equal(judgeTicks(calm(OFF_MS), busy(OVER_MS)).kind, "inconclusive");
});

await test("a calm pass within the budget still loses the tick rate at a full tick", () => {
  assert.deepEqual(judgeTicks(calm(48), calm(50)), { kind: "measured", budgetMs: 50.5, withinBudget: true, keepsTickRate: false });
});
