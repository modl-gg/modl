import assert from "node:assert/strict";
import test from "node:test";
import { COVERAGE, defineScenario, restartsDue, stepVerdict, unkeptRestart, type StepRecord } from "./framework";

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
  assert.deepEqual(stepVerdict(step({ ok: false, error: "no answer", diedServers: ["paper exited (code 137, OOM killed)"] }), null),
    { kind: "failed", error: "no answer; paper exited (code 137, OOM killed)" });
  assert.deepEqual(stepVerdict(step({ ok: false }), null), { kind: "failed", error: "the step failed" });
  assert.deepEqual(stepVerdict(step(), null), { kind: "failed", error: "the step failed" });
});

const OWED_AT = "2026-12-26T10:00:00.000Z";
const LATER = "2026-12-26T10:05:00.000Z";
const plain = defineScenario({ name: "plain", description: "", topologies: ["network"], coverage: COVERAGE.everywhere, run: async () => Promise.resolve() });
const restartsFirst = defineScenario({ ...plain, name: "restarts-first", restartsCoreFirst: true });

await test("owed servers restart before a scenario, except the core server when the scenario stops it first itself", () => {
  assert.deepEqual(restartsDue(plain, ["proxy", "lobby"], "proxy"), ["proxy", "lobby"]);
  assert.deepEqual(restartsDue(restartsFirst, ["proxy", "lobby"], "proxy"), ["lobby"]);
  assert.deepEqual(restartsDue(restartsFirst, ["proxy"], "proxy"), []);
  assert.deepEqual(restartsDue(plain, [], "proxy"), []);
});

await test("a scenario that says it restarts the core server first fails when an owed restart outlives it", () => {
  assert.equal(unkeptRestart(restartsFirst, "proxy", OWED_AT, OWED_AT), "restarts-first says it restarts proxy first, but it never stopped it");
  assert.equal(unkeptRestart(restartsFirst, "proxy", OWED_AT, null), null);
  assert.equal(unkeptRestart(restartsFirst, "proxy", OWED_AT, LATER), null);
  assert.equal(unkeptRestart(restartsFirst, "proxy", null, LATER), null);
  assert.equal(unkeptRestart(plain, "proxy", null, OWED_AT), null);
});
