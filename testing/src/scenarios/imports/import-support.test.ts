import assert from "node:assert/strict";
import test from "node:test";
import { detectedSources, typeOrdinalOf } from "./import-support";

await test("a kick keeps its ordinal 0", () => {
  assert.equal(typeOrdinalOf({ typeOrdinal: 0 }), 0);
  assert.equal(typeOrdinalOf({ typeOrdinal: 2 }), 2);
});

await test("a punishment without a numeric type is no kick", () => {
  assert.equal(typeOrdinalOf({}), null);
  assert.equal(typeOrdinalOf(undefined), null);
  assert.equal(typeOrdinalOf({ typeOrdinal: "0" }), null);
});

await test("only the sources found here are detected, not the supported ones", () => {
  const line = "Found here: advancedban, vanilla. Supported: advancedban, banmanager, bansystem, libertybans, litebans, vanilla.";
  assert.deepEqual(detectedSources(line), ["advancedban", "vanilla"]);
  assert.deepEqual(detectedSources("No supported plugin was found here."), []);
  assert.deepEqual(detectedSources(null), []);
});
