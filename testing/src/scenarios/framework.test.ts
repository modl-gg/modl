import assert from "node:assert/strict";
import test from "node:test";
import { stepVerdict, type StepRecord } from "./framework";

const HEAP = "the live heap after a full GC grows by at most the replay budget";
const BUDGET = "median round MSPT with recording is within the budget";
const CONTENDED = "processes outside this scenario kept at least half the host CPUs busy";

function step(overrides: Partial<StepRecord> = {}): StepRecord {
  return { name: "recording stays within the MSPT budget", ok: true, ms: 1, checks: [], evidence: [], ...overrides };
}

await test("a step with every check passing passes", () => {
  assert.deepEqual(stepVerdict(step({ checks: [{ name: HEAP, ok: true }, { name: BUDGET, ok: true }] }), { value: 7 }), { kind: "passed", value: 7 });
});

await test("a contended measurement with passing checks is inconclusive", () => {
  assert.deepEqual(stepVerdict(step({ checks: [{ name: HEAP, ok: true }], inconclusive: CONTENDED }), { value: 7 }), { kind: "inconclusive", reason: CONTENDED });
});

await test("a heap failure is never inconclusive and keeps the contended budget in its reason", () => {
  assert.deepEqual(stepVerdict(step({ checks: [{ name: HEAP, ok: false }], inconclusive: CONTENDED }), { value: 7 }),
    { kind: "failed", error: `failed checks: ${HEAP}; inconclusive: ${CONTENDED}` });
});

await test("a heap failure and a budget failure are both named", () => {
  assert.deepEqual(stepVerdict(step({ checks: [{ name: HEAP, ok: false }, { name: BUDGET, ok: false }] }), { value: 7 }),
    { kind: "failed", error: `failed checks: ${HEAP}; ${BUDGET}` });
});

await test("failed checks are named beside the error that ended the step", () => {
  assert.deepEqual(stepVerdict(step({ ok: false, error: "tick times could not be read", checks: [{ name: HEAP, ok: false }] }), null),
    { kind: "failed", error: `failed checks: ${HEAP}; tick times could not be read` });
  assert.deepEqual(stepVerdict(step({ ok: false }), null), { kind: "failed", error: "the step failed" });
  assert.deepEqual(stepVerdict(step(), null), { kind: "failed", error: "the step failed" });
});
