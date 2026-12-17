import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { z } from "zod";
import { MOD_LOADERS, MOD_TARGETS, MOD_TARGETS_SCHEMA_FILE, modTargetsSchema, versionInRange } from "./mod-targets";

await test("the harness validates every loader's targets.json with exactly the shared targets.schema.json", () => {
  const shared: unknown = JSON.parse(readFileSync(MOD_TARGETS_SCHEMA_FILE, "utf8"));
  assert.deepEqual(z.toJSONSchema(modTargetsSchema), shared);
});

await test("every mod loader lists at least one target", () => {
  for (const loader of MOD_LOADERS) assert.ok(MOD_TARGETS[loader].length > 0, loader);
});

await test("a PacketEvents support kind the schema does not know is refused", () => {
  const target = { minecraft: "26.2", java: 25, packetEvents: { support: "maybe" }, proxyForwarding: { support: "supported" } };
  assert.equal(modTargetsSchema.safeParse({ targets: [target] }).success, false);
});

await test("a proxy forwarding limitation without a reason is refused", () => {
  const target = { minecraft: "26.4", java: 25, packetEvents: { support: "supported" }, proxyForwarding: { support: "unavailable" } };
  assert.equal(modTargetsSchema.safeParse({ targets: [target] }).success, false);
});

await test("a PacketEvents range is read as space-separated comparators", () => {
  assert.ok(versionInRange("2.15.1", ">=2.14.0 <=2.15.1"));
  assert.ok(!versionInRange("2.15.2", ">=2.14.0 <=2.15.1"));
  assert.ok(versionInRange("2.15.1", "<=2.15.1"));
});
