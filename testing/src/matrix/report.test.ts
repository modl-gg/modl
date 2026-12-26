import assert from "node:assert/strict";
import test from "node:test";
import { suiteCounts, type SuiteResult, type SuiteSummary } from "../scenarios/suite-summary";
import type { MatrixJob } from "./plan";
import { inconclusiveResults, jobFailed, markdown, notCoveredNotice, notProvenResults, outcomeCounts, type JobOutcome } from "./report";

const JOB: MatrixJob = {
  id: "standalone-latest-replay-load",
  topology: "standalone",
  line: "latest",
  timingPlace: { topology: "standalone", line: "latest", variant: null },
  bootPlace: { topology: "standalone", line: "latest", variant: "claimed" },
  scenarios: ["replay-load"],
  flags: [],
  estimateSeconds: 600,
  memoryMb: 3584,
  exclusive: "alone",
  retryFailed: true,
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
  assert.equal(outcomeCounts(counted), "1 passed, 0 failed, 0 flaky, 1 inconclusive, 0 known broken, 0 skipped");
  assert.deepEqual(inconclusiveResults([run]).map(({ result }) => result.scenario), ["replay-load"]);
});

await test("the matrix summary lists inconclusive scenarios in their own section and column", () => {
  const report = markdown({ tier: "full", notCovered: null, capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes: [outcome([stillInconclusive])], notStarted: [], seconds: 600, plannedSeconds: 600 });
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
  const report = markdown({ tier: "full", notCovered: null, capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes: [run], notStarted: [], seconds: 600, plannedSeconds: 600 });
  assert.match(report, /## Failures\n\n- \*\*standalone-latest-replay-load \/ replay-load\*\*: .*live heap.*; median round MSPT/);
  assert.doesNotMatch(report, /## Inconclusive/);
});

await test("a skipped scenario fails its job and is listed with its reason, because the plan places only scenarios that apply", () => {
  const results: SuiteResult[] = [{ scenario: "smoke", status: "passed" }, { scenario: "setup-wizard", status: "skipped", reason: "the instance is already claimed" }];
  assert.equal(summary(results).ok, true);
  const run = outcome(results);
  assert.equal(jobFailed(run), true);
  assert.equal(outcomeCounts(summary(results)), "1 passed, 0 failed, 0 flaky, 0 inconclusive, 0 known broken, 1 skipped");
  const report = markdown({ tier: "full", notCovered: null, capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes: [run], notStarted: [], seconds: 600, plannedSeconds: 600 });
  assert.match(report, /## Failures\n\n- \*\*standalone-latest-replay-load \/ setup-wizard\*\* was skipped although the plan placed it here: the instance is already claimed\n/);
});

await test("a scenario that passes after an inconclusive attempt is flaky, not inconclusive", () => {
  const counts = suiteCounts([{ scenario: "replay-load", status: "passed", firstAttempt: { reason: CONTENDED } }]);
  assert.equal(counts.flaky, 1);
  assert.equal(counts.inconclusive, 0);
});

await test("a tier that leaves load scenarios out says so in its summary", () => {
  const notCovered = notCoveredNotice(["replay-load", "voice-load", "live-load"]);
  assert.equal(notCovered, "Not covered here: replay-load, voice-load, and live-load. Run `matrix --tier load` for them.");
  assert.equal(notCoveredNotice([]), null);
  const report = markdown({ tier: "full", notCovered, capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes: [], notStarted: [], seconds: 600, plannedSeconds: 600 });
  assert.ok(report.includes("Not covered here: replay-load, voice-load, and live-load."));
});

await test("a result that stays inconclusive is not proven in the load tier, and only there", () => {
  const outcomes = [outcome([stillInconclusive])];
  assert.deepEqual(notProvenResults("load", outcomes).map(({ result }) => result.scenario), ["replay-load"]);
  assert.deepEqual(notProvenResults("full", outcomes), []);
  assert.deepEqual(notProvenResults("load", [outcome([{ scenario: "replay-load", status: "passed", firstAttempt: { reason: CONTENDED } }])]), []);
  const report = markdown({ tier: "load", notCovered: null, capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 }, outcomes, notStarted: [], seconds: 600, plannedSeconds: 600 });
  assert.match(report, /## Not proven \(measured on a contended host, also on the retry, so this tier fails\)\n\n- standalone-latest-replay-load/);
  assert.doesNotMatch(report, /## Inconclusive/);
});
