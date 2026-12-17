import assert from "node:assert/strict";
import test from "node:test";
import { countersFrom, cpuLoadBetween, hostSaturated } from "./host-cpu";

const BEFORE = [
  "cpu  5566437 0 757658 20917532 225374 0 159127 0 0 0",
  "cpu0 439252 0 108519 2163069 12603 0 94914 0 0 0",
  "cpu1 560420 0 73784 2093855 22737 0 14844 0 0 0",
  "intr 1 2 3",
  "---modl-cgroup---",
  "usage_usec 1000000",
  "user_usec 800000",
  "system_usec 200000",
  "nr_throttled 0",
  "throttled_usec 0",
].join("\n");

const AFTER = [
  "cpu  5566737 0 757758 20917632 225374 0 159127 0 0 0",
  "cpu0 439402 0 108569 2163119 12603 0 94914 0 0 0",
  "cpu1 560570 0 73834 2093905 22737 0 14844 0 0 0",
  "---modl-cgroup---",
  "usage_usec 3000000",
  "throttled_usec 500000",
].join("\n");

await test("the load between two samples splits the host's busy cores into this container and everything else", () => {
  const load = cpuLoadBetween(countersFrom(BEFORE, 0), countersFrom(AFTER, 2000));
  assert.deepEqual(load, { hostCpus: 2, hostBusyCores: 1.6, containerCores: 1, otherCores: 0.6, throttledShare: 0.25 });
  assert.equal(hostSaturated(load), true);
  assert.equal(hostSaturated({ ...load, hostBusyCores: 1.4 }), false);
});

await test("a container without cgroup CPU accounting still reports the host load", () => {
  const withoutCgroup = (text: string) => text.split("---modl-cgroup---")[0] ?? "";
  const load = cpuLoadBetween(countersFrom(withoutCgroup(BEFORE), 0), countersFrom(withoutCgroup(AFTER), 2000));
  assert.deepEqual(load, { hostCpus: 2, hostBusyCores: 1.6, containerCores: null, otherCores: null, throttledShare: null });
});

await test("an answer without a cpu line is refused", () => {
  assert.throws(() => countersFrom("intr 1 2 3", 0), /no cpu line/);
});
