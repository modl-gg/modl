import assert from "node:assert/strict";
import test from "node:test";
import { FAINT_SHARE, pictureChanged } from "./compare";

const TOTAL = 1_000_000;

await test("an identical picture is unchanged", () => {
  assert.equal(pictureChanged({ strong: 0, faint: 0, total: TOTAL }), false);
  assert.equal(pictureChanged({ strong: 0, faint: 0, total: 0 }), false);
});

await test("one clearly different pixel is a change", () => {
  assert.equal(pictureChanged({ strong: 1, faint: 0, total: TOTAL }), true);
});

await test("faint differences count only above their share of the picture", () => {
  assert.equal(pictureChanged({ strong: 0, faint: TOTAL * FAINT_SHARE, total: TOTAL }), false);
  assert.equal(pictureChanged({ strong: 0, faint: TOTAL * FAINT_SHARE + 1, total: TOTAL }), true);
});
