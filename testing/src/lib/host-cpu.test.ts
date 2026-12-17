import assert from "node:assert/strict";
import test from "node:test";
import { cgroupValue, contendedFromOutside, cpuLoadBetween, hostTicksFrom, processMicrosFrom, type CpuCounters } from "./host-cpu";

const BEFORE_STAT = [
  "cpu  5566437 0 757658 20917532 225374 0 159127 0 0 0",
  "cpu0 439252 0 108519 2163069 12603 0 94914 0 0 0",
  "cpu1 560420 0 73784 2093855 22737 0 14844 0 0 0",
  "cpu2 560420 0 73784 2093855 22737 0 14844 0 0 0",
  "cpu3 560420 0 73784 2093855 22737 0 14844 0 0 0",
  "intr 1 2 3",
].join("\n");

const AFTER_STAT = [
  "cpu  5567037 0 757858 20917732 225374 0 159127 0 0 0",
  "cpu0 439252 0 108519 2163069 12603 0 94914 0 0 0",
  "cpu1 560420 0 73784 2093855 22737 0 14844 0 0 0",
  "cpu2 560420 0 73784 2093855 22737 0 14844 0 0 0",
  "cpu3 560420 0 73784 2093855 22737 0 14844 0 0 0",
].join("\n");

function counters(stat: string, atMs: number, ownMicros: number | null, throttledMicros: number | null): CpuCounters {
  return { atMs, ...hostTicksFrom(stat), ownMicros, throttledMicros };
}

await test("the scenario's own servers and bots are not counted as contention", () => {
  const load = cpuLoadBetween(counters(BEFORE_STAT, 0, 1_000_000, 0), counters(AFTER_STAT, 2000, 7_400_000, 500_000));
  assert.deepEqual(load, { hostCpus: 4, hostBusyCores: 3.2, ownCores: 3.2, externalCores: 0, throttledShare: 0.25 });
  assert.equal(contendedFromOutside(load), false);
});

await test("load from outside the scenario on half the host's CPUs is contention", () => {
  const load = cpuLoadBetween(counters(BEFORE_STAT, 0, 1_000_000, 0), counters(AFTER_STAT, 2000, 3_400_000, 0));
  assert.deepEqual(load, { hostCpus: 4, hostBusyCores: 3.2, ownCores: 1.2, externalCores: 2, throttledShare: 0 });
  assert.equal(contendedFromOutside(load), true);
  assert.equal(contendedFromOutside({ ...load, externalCores: 1.9 }), false);
});

await test("without the scenario's own CPU time nothing counts as contention", () => {
  const load = cpuLoadBetween(counters(BEFORE_STAT, 0, null, null), counters(AFTER_STAT, 2000, null, null));
  assert.deepEqual(load, { hostCpus: 4, hostBusyCores: 3.2, ownCores: null, externalCores: null, throttledShare: null });
  assert.equal(contendedFromOutside(load), false);
});

await test("cgroup and process CPU times are read in microseconds", () => {
  assert.equal(cgroupValue("usage_usec 3000000\nuser_usec 1\nthrottled_usec 500000", "usage_usec"), 3_000_000);
  assert.equal(cgroupValue("usage_usec 3000000", "throttled_usec"), null);
  assert.equal(processMicrosFrom("4242 (node botd (x)) S 1 4242 4242 0 -1 4194560 100 0 0 0 250 50 0 0 20 0 11 0 1 2 3"), 3_000_000);
  assert.equal(processMicrosFrom(""), null);
});

await test("an answer without a cpu line is refused", () => {
  assert.throws(() => hostTicksFrom("intr 1 2 3"), /no cpu line/);
});
