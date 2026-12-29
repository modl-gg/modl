import assert from "node:assert/strict";
import test from "node:test";
import { jsonString } from "../lib/panel/http";
import { findInJson, hasInJson } from "./json";

const ANSWER = { tickets: [{ id: "a", closedAt: null }, { id: "b", messages: [{ id: "c" }] }] };

function hasId(id: string): (candidate: unknown) => boolean {
  return (candidate) => jsonString(candidate, "id") === id;
}

await test("a value at any depth is found", () => {
  assert.deepEqual(findInJson(ANSWER, hasId("c")), { id: "c" });
  assert.equal(hasInJson(ANSWER, hasId("c")), true);
});

await test("a value that is not there is not found", () => {
  assert.equal(findInJson(ANSWER, hasId("d")), undefined);
  assert.equal(hasInJson(ANSWER, hasId("d")), false);
});

await test("a match whose value is null counts as found", () => {
  assert.equal(findInJson(ANSWER, (candidate) => candidate === null), null);
  assert.equal(hasInJson(ANSWER, (candidate) => candidate === null), true);
});
