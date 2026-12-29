import assert from "node:assert/strict";
import test from "node:test";
import type { CpuLoad } from "../../lib/docker/host-cpu";
import { contendedBefore, type TimedLoad } from "./host-load-watch";

const QUIET: CpuLoad = { hostCpus: 10, hostBusyCores: 3, ownCores: 3, externalCores: 0, throttledShare: 0, machine: { cpus: 10, externalCores: 1 } };
const BUILD_RUNNING: CpuLoad = { ...QUIET, machine: { cpus: 10, externalCores: 6 } };
const FAILED_AT = 325_000;

function samples(contended: (atMs: number) => boolean): TimedLoad[] {
  return Array.from({ length: 65 }, (_, index) => (index + 1) * 5000)
    .map((atMs) => ({ atMs, load: contended(atMs) ? BUILD_RUNNING : QUIET }));
}

await test("a build during the last minute before a failure is contention", () => {
  assert.equal(contendedBefore(samples((atMs) => atMs > 285_000 && atMs <= 310_000), FAILED_AT), true);
});

await test("a build that ended long before the failure does not excuse it", () => {
  assert.equal(contendedBefore(samples((atMs) => atMs <= 200_000), FAILED_AT), false);
});

await test("a build that began after the failure does not excuse it", () => {
  assert.equal(contendedBefore(samples((atMs) => atMs > 210_000), 200_000), false);
});

await test("a failure without samples is not excused", () => {
  assert.equal(contendedBefore([], FAILED_AT), false);
});
