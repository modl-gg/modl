import assert from "node:assert/strict";
import test from "node:test";
import { typeOrdinalOf } from "./import-support";

await test("a kick keeps its ordinal 0", () => {
  assert.equal(typeOrdinalOf({ typeOrdinal: 0 }), 0);
  assert.equal(typeOrdinalOf({ typeOrdinal: 2 }), 2);
});

await test("a punishment without a numeric type is no kick", () => {
  assert.equal(typeOrdinalOf({}), null);
  assert.equal(typeOrdinalOf(undefined), null);
  assert.equal(typeOrdinalOf({ typeOrdinal: "0" }), null);
});
