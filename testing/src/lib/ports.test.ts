import assert from "node:assert/strict";
import test from "node:test";
import { harnessHostPorts } from "./host-slot";
import { candidatePorts } from "./ports";

function first(count: number, ports: Generator<number>): number[] {
  const taken: number[] = [];
  for (const port of ports) {
    taken.push(port);
    if (taken.length === count) break;
  }
  return taken;
}

await test("ports are tried nearest first, skipping the reserved ones", () => {
  assert.deepEqual(first(4, candidatePorts(18124, new Set([18123, 18124, 18125]))), [18126, 18122, 18127, 18121]);
});

await test("the search stays inside the unprivileged range", () => {
  assert.deepEqual(first(3, candidatePorts(65535, new Set())), [65535, 65534, 65533]);
  assert.deepEqual(first(2, candidatePorts(1025, new Set())), [1025, 1026]);
});

await test("no candidate anywhere in the range is a harness port of any slot", () => {
  const reserved = harnessHostPorts();
  const candidates = [...candidatePorts(18130, reserved)];
  assert.ok(candidates.every((port) => !reserved.has(port)));
  assert.equal(candidates.length, 65535 - 1025 + 1 - reserved.size);
});
