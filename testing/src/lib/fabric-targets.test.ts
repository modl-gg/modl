import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { z } from "zod";
import { FABRIC_TARGETS_SCHEMA_FILE, fabricTargetsSchema, versionInRange } from "./fabric-targets";

await test("the harness validates targets.json with exactly the shared targets.schema.json", () => {
  const shared: unknown = JSON.parse(readFileSync(FABRIC_TARGETS_SCHEMA_FILE, "utf8"));
  assert.deepEqual(z.toJSONSchema(fabricTargetsSchema), shared);
});

await test("a PacketEvents support kind the schema does not know is refused", () => {
  const target = { minecraft: "26.2", java: 25, packetEvents: { support: "maybe" } };
  assert.equal(fabricTargetsSchema.safeParse({ targets: [target] }).success, false);
});

await test("a PacketEvents range is read as space-separated comparators", () => {
  assert.ok(versionInRange("2.15.1", ">=2.14.0 <=2.15.1"));
  assert.ok(!versionInRange("2.15.2", ">=2.14.0 <=2.15.1"));
  assert.ok(versionInRange("2.15.1", "<=2.15.1"));
});
