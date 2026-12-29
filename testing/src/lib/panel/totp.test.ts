import assert from "node:assert/strict";
import test from "node:test";
import { stepAt, usableStep } from "./totp";

const PERIOD_MS = 30_000;
const CURRENT = 60_000_000;
const PERIOD_START = CURRENT * PERIOD_MS;
const UNUSED = -1;

await test("the first code is always the current one", () => {
  for (const intoPeriod of [0, 1000, 29_999]) {
    assert.deepEqual(usableStep(UNUSED, PERIOD_START + intoPeriod), { step: CURRENT, waitMs: 0 });
  }
});

await test("the code of a later period than the last used one is used at once", () => {
  assert.deepEqual(usableStep(CURRENT - 1, PERIOD_START), { step: CURRENT, waitMs: 0 });
});

await test("after the current code the next one waits until the period is three seconds old", () => {
  assert.deepEqual(usableStep(CURRENT, PERIOD_START + 500), { step: CURRENT + 1, waitMs: 2500 });
  assert.deepEqual(usableStep(CURRENT, PERIOD_START + 3000), { step: CURRENT + 1, waitMs: 0 });
  assert.deepEqual(usableStep(CURRENT, PERIOD_START + 29_000), { step: CURRENT + 1, waitMs: 0 });
});

await test("a code is never more than one period ahead", () => {
  const usable = usableStep(CURRENT + 1, PERIOD_START + 10_000);
  assert.deepEqual(usable, { step: CURRENT + 2, waitMs: 23_000 });
  assert.equal(stepAt(PERIOD_START + 10_000 + usable.waitMs), CURRENT + 1);
});
