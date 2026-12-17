import assert from "node:assert/strict";
import test from "node:test";
import { knownArtifacts } from "./artifacts";

await test("every pinned artifact has its own cache file", () => {
  const pins = knownArtifacts();
  assert.equal(new Set(pins.map((pin) => pin.file)).size, pins.length);
});
