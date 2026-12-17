import assert from "node:assert/strict";
import test from "node:test";
import { HARNESS_SLOTS, harnessHostPorts, TOPOLOGY_BASE_PORTS } from "./host-slot";

await test("the harness host ports cover every base port of every topology in every slot", () => {
  const ports = harnessHostPorts();
  const bases = Object.values(TOPOLOGY_BASE_PORTS).flatMap((table) => Object.values(table));
  assert.equal(ports.size, bases.length * HARNESS_SLOTS);
  for (const port of [18123, 18124, 18125, 25700, 25753, 18123 + 1000 * (HARNESS_SLOTS - 1)]) assert.ok(ports.has(port), String(port));
  assert.ok(!ports.has(18123 + 1000 * HARNESS_SLOTS));
});
