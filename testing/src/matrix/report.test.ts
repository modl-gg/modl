import assert from "node:assert/strict";
import test from "node:test";
import { suiteCounts, type SuiteResult } from "../scenarios/framework/suite-summary";
import { jobOutcome, matrixJob, matrixRun, suiteSummary as summary } from "./matrix-fixtures";
import { inconclusiveResults, jobFailed, jobTimeoutMs, markdown, notCoveredNotice, notProvenResults, outcomeCounts, type JobOutcome } from "./report";

const JOB = matrixJob({ id: "standalone-latest-replay-load", scenarios: ["replay-load"], exclusive: "alone" });

const DIRECTORY = "/r/matrix/t";

const CONTENDED = "the median round MSPT with recording was measured while processes outside this scenario kept at least half the host CPUs busy";

function outcome(results: SuiteResult[], overrides: Partial<JobOutcome> = {}): JobOutcome {
  return jobOutcome(JOB, results, overrides);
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
  const report = markdown(matrixRun([outcome([stillInconclusive])]), DIRECTORY);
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
  const report = markdown(matrixRun([run]), DIRECTORY);
  assert.match(report, /## Failures\n\n- \*\*standalone-latest-replay-load \/ replay-load\*\*: .*live heap.*; median round MSPT/);
  assert.doesNotMatch(report, /## Inconclusive/);
});

await test("a skipped scenario fails its job and is listed with its reason, because the plan places only scenarios that apply", () => {
  const results: SuiteResult[] = [{ scenario: "smoke", status: "passed" }, { scenario: "setup-wizard", status: "skipped", reason: "the instance is already claimed" }];
  assert.equal(summary(results).ok, true);
  const run = outcome(results);
  assert.equal(jobFailed(run), true);
  assert.equal(outcomeCounts(summary(results)), "1 passed, 0 failed, 0 flaky, 0 inconclusive, 0 known broken, 1 skipped");
  const report = markdown(matrixRun([run]), DIRECTORY);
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
  const report = markdown(matrixRun([], { notCovered }), DIRECTORY);
  assert.ok(report.includes("Not covered here: replay-load, voice-load, and live-load."));
});

await test("a result that stays inconclusive is not proven in the load tier, and only there", () => {
  const outcomes = [outcome([stillInconclusive])];
  assert.deepEqual(notProvenResults(["load"], outcomes).map(({ result }) => result.scenario), ["replay-load"]);
  assert.deepEqual(notProvenResults(["full"], outcomes), []);
  assert.deepEqual(notProvenResults(["load"], [outcome([{ scenario: "replay-load", status: "passed", firstAttempt: { reason: CONTENDED } }])]), []);
  const report = markdown(matrixRun(outcomes, { tiers: ["load"] }), DIRECTORY);
  assert.match(report, /## Not proven \(measured on a contended host, also on the retry, so this tier fails\)\n\n- standalone-latest-replay-load/);
  assert.doesNotMatch(report, /## Inconclusive/);
});

await test("a job is interrupted after an hour, or after 4 times its estimate when that is longer", () => {
  assert.equal(jobTimeoutMs({ estimateSeconds: 300 }), 60 * 60_000);
  assert.equal(jobTimeoutMs({ estimateSeconds: 1200 }), 80 * 60_000);
});

await test("a run that is still going names the jobs without a result, and a stopped one the jobs that never started", () => {
  const waiting = matrixJob({ id: "network-latest", topology: "network" });
  const outcomes = [outcome([{ scenario: "replay-load", status: "passed" }])];
  const going = markdown(matrixRun(outcomes, { finished: false, jobs: [JOB, waiting] }), DIRECTORY);
  assert.match(going, /\nNot finished: 1 of 2 jobs have no result yet\.\n/);
  assert.match(going, /\| network-latest \| - \| - \| no result yet \|/);
  const stopped = markdown(matrixRun(outcomes, { jobs: [JOB, waiting] }), DIRECTORY);
  assert.match(stopped, /\nInterrupted: 1 queued jobs were not started\.\n/);
  assert.match(stopped, /\| network-latest \| - \| - \| not started \|/);
  assert.doesNotMatch(markdown(matrixRun(outcomes), DIRECTORY), /Interrupted|Not finished/);
});

await test("carried passes are listed with their run and place, and a flaky one keeps its reason", () => {
  const report = markdown(matrixRun([], {
    carried: [
      { run: "monday", place: "standalone@latest", result: { scenario: "smoke", status: "passed", seconds: 12.4 } },
      { run: "monday", place: "standalone@latest", result: { scenario: "gui", status: "passed", seconds: 30, firstAttempt: { reason: "the menu stayed closed" } } },
      { run: "tuesday", place: "network@latest", result: { scenario: "smoke", status: "passed" } },
    ],
  }), DIRECTORY);
  assert.match(report, /\n3 passes were carried over from earlier runs on the same inputs\.\n/);
  assert.match(report, /## Carried over\n\n- standalone@latest in monday: smoke \(12 s\), gui \(30 s\)\n- network@latest in tuesday: smoke\n/);
  assert.match(report, /## Flaky .*\n\n- standalone@latest \/ gui \(carried over from monday\): first attempt the menu stayed closed\n/);
});

await test("links to reports and logs open from the folder of the summary", () => {
  const reportFile = (name: string) => `/r/scenarios/standalone/${name}.json`;
  const passedLate = (name: string): SuiteResult => ({ scenario: name, status: "passed", firstAttempt: { reason: "late", report: reportFile(name) } });
  const failing = outcome([
    { scenario: "smoke", status: "failed", reason: "no join", report: reportFile("smoke"), firstAttempt: { reason: "late", report: reportFile("smoke-first") } },
    passedLate("gui"),
  ]);
  const crashed = outcome([], { summary: null, exitCode: 1, log: `${DIRECTORY}/${JOB.id}.log` });
  const report = markdown(matrixRun([failing, crashed], { carried: [{ run: "monday", place: "standalone@latest", result: passedLate("report") }] }), DIRECTORY);
  const reportLink = (name: string) => `([report](../../scenarios/standalone/${name}.json))`;
  assert.ok(report.includes(`no join ${reportLink("smoke")}; first attempt: late ${reportLink("smoke-first")}\n`), report);
  assert.ok(report.includes(`gui: first attempt late ${reportLink("gui")}\n`), report);
  assert.ok(report.includes(`(carried over from monday): first attempt late ${reportLink("report")}\n`), report);
  assert.ok(report.includes(`did not report a summary; see [its log](${JOB.id}.log)\n`), report);
});

await test("boot problems, unclean stops, and memory are shown as information and fail nothing", () => {
  const results: SuiteResult[] = [{ scenario: "replay-load", status: "passed" }];
  const observed = summary(results, {
    bootProblems: [{ server: "paper", message: "Could not load\n  the thing" }],
    uncleanStops: [{ server: "proxy", exitCode: 137 }, { server: "paper", exitCode: null }],
    memory: [{ server: "paper", usedMb: 2300 }],
  });
  const lower = jobOutcome(matrixJob({ id: "standalone-folia", line: "folia" }), results, { summary: summary(results, { memory: [{ server: "paper", usedMb: 1900 }] }) });
  const run = outcome(results, { summary: observed });
  assert.equal(jobFailed(run), false);
  const report = markdown(matrixRun([run, lower]), DIRECTORY);
  assert.match(report, /## Console problems during the boot \(information, not a failure\)\n\n- standalone-latest-replay-load \/ paper: Could not load the thing\n/);
  assert.match(report, /## Servers that did not stop cleanly .*\n\n- standalone-latest-replay-load \/ proxy: exit code 137\n- standalone-latest-replay-load \/ paper: no exit code\n/);
  assert.match(report, /\| standalone \| paper \| 2300 MB \| standalone-latest-replay-load \|/);
  assert.doesNotMatch(report, /1900 MB|## Failures/);
});
