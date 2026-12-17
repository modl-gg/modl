import assert from "node:assert/strict";
import test from "node:test";
import { suiteCounts, type SuiteResult, type SuiteSummary } from "../scenarios/suite-summary";
import type { MatrixJob } from "./plan";
import { inconclusiveResults, jobFailed, markdown, outcomeCounts, type JobOutcome } from "./report";

const JOB: MatrixJob = {
  id: "standalone-latest-replay-load",
  topology: "standalone",
  line: "latest",
  timingPlace: { topology: "standalone", line: "latest", variant: null },
  scenarios: ["replay-load"],
  flags: [],
  estimateSeconds: 600,
  memoryMb: 3584,
  exclusive: true,
};

const CONTENDED = "the median round MSPT with recording was measured while processes outside this scenario kept at least half the host CPUs busy";

function summary(results: SuiteResult[]): SuiteSummary {
  const counts = suiteCounts(results);
  return { topology: "standalone", line: "latest", interrupted: null, ...counts, ok: counts.failed === 0, teardown: { clean: true }, results, knownBreakages: [] };
}

function outcome(results: SuiteResult[]): JobOutcome {
  return { job: JOB, lane: 0, seconds: 600, exitCode: 0, timedOut: false, summary: summary(results), log: null, crash: null };
}

const stillInconclusive: SuiteResult = { scenario: "replay-load", status: "inconclusive", reason: CONTENDED, firstAttempt: { reason: CONTENDED } };

await test("a scenario still inconclusive after its retry is counted apart and does not fail the job", () => {
  const results: SuiteResult[] = [{ scenario: "smoke", status: "passed" }, stillInconclusive];
  const counted = summary(results);
  assert.equal(counted.inconclusive, 1);
  assert.equal(counted.failed, 0);
  assert.equal(counted.flaky, 0);
  assert.equal(counted.ok, true);
  const run = outcome(results);
  assert.equal(jobFailed(run), false);
  assert.equal(outcomeCounts(counted), "1 passed, 0 failed, 0 flaky, 1 inconclusive, 0 known broken");
  assert.deepEqual(inconclusiveResults([run]).map(({ result }) => result.scenario), ["replay-load"]);
});

await test("the matrix summary lists inconclusive scenarios in their own section and column", () => {
  const report = markdown({ tier: "full", capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes: [outcome([stillInconclusive])], notStarted: [], seconds: 600, plannedSeconds: 600 });
  assert.match(report, /\| Job \| Lane \| Passed \| Failed \| Flaky \| Inconclusive \| Known broken \| Skipped \| Time \|/);
  assert.match(report, /\| standalone-latest-replay-load \| 0 \| 0 \| 0 \| 0 \| 1 \| 0 \| 0 \| 600 s \|/);
  assert.match(report, /## Inconclusive \(measured on a contended host, also on the retry\)\n\n- standalone-latest-replay-load \/ replay-load: the median round/);
  assert.doesNotMatch(report, /## Failures/);
});

await test("a budget failure on a quiet host fails the job, and a failure that names the heap and the budget keeps both", () => {
  const reason = 'step "recording stays within the MSPT budget" failed: failed checks: the live heap after a full GC grows by at most the replay budget; median round MSPT with recording is within the budget';
  const results: SuiteResult[] = [{ scenario: "replay-load", status: "failed", reason, firstAttempt: { reason: CONTENDED } }];
  assert.equal(suiteCounts(results).inconclusive, 0);
  const run = outcome(results);
  assert.equal(jobFailed(run), true);
  const report = markdown({ tier: "full", capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes: [run], notStarted: [], seconds: 600, plannedSeconds: 600 });
  assert.match(report, /## Failures\n\n- \*\*standalone-latest-replay-load \/ replay-load\*\*: .*live heap.*; median round MSPT/);
  assert.doesNotMatch(report, /## Inconclusive/);
});

await test("a scenario that passes after an inconclusive attempt is flaky, not inconclusive", () => {
  const counts = suiteCounts([{ scenario: "replay-load", status: "passed", firstAttempt: { reason: CONTENDED } }]);
  assert.equal(counts.flaky, 1);
  assert.equal(counts.inconclusive, 0);
});
