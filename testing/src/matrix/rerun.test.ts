import assert from "node:assert/strict";
import test from "node:test";
import { setImmediate } from "node:timers/promises";
import { suiteCounts, suiteVerdict, type SuiteResult } from "../scenarios/suite-summary";
import type { MatrixJob } from "./plan";
import { jobFailed, notProvenResults, type JobOutcome } from "./report";
import { rerunAlone } from "./rerun";

const LOAD_JOB: MatrixJob = {
  id: "standalone-latest-live-load",
  topology: "standalone",
  line: "latest",
  timingPlace: { topology: "standalone", line: "latest", variant: null },
  bootPlace: { topology: "standalone", line: "latest", variant: "claimed" },
  scenarios: ["live-load"],
  flags: ["--claim"],
  estimateSeconds: 700,
  memoryMb: 3584,
  exclusive: "load",
  retryFailed: false,
};

const LATE = "the report was not analyzed in time";
const passed: SuiteResult = { scenario: "live-load", status: "passed", report: "alone.json" };
const failed: SuiteResult = { scenario: "live-load", status: "failed", reason: LATE, report: "beside.json" };
const inconclusive: SuiteResult = { scenario: "live-load", status: "inconclusive", reason: "the host was contended", report: "beside.json" };

function outcome(job: MatrixJob, results: SuiteResult[], overrides: Partial<JobOutcome> = {}): JobOutcome {
  const summary = { topology: job.topology, line: job.line, ...suiteVerdict(results, null, { clean: true }) };
  return { job, lane: 0, seconds: 700, exitCode: summary.ok ? 0 : 1, timedOut: false, summary, log: null, crash: null, ...overrides };
}

interface Rerun {
  settled: JobOutcome;
  jobs: readonly MatrixJob[];
}

async function rerun(first: JobOutcome, again: (job: MatrixJob) => JobOutcome[]): Promise<Rerun> {
  const jobs: MatrixJob[] = [];
  const [settled] = await rerunAlone([first], async (wanted) => {
    await setImmediate();
    jobs.push(...wanted);
    return wanted.flatMap(again);
  });
  assert.ok(settled);
  return { settled, jobs };
}

await test("a load job that fails beside others runs again alone, and a pass there is flaky with the first reason", async () => {
  const { settled, jobs } = await rerun(outcome(LOAD_JOB, [failed]), (job) => [outcome(job, [passed])]);
  assert.deepEqual(jobs, [{ ...LOAD_JOB, id: "standalone-latest-live-load-alone", exclusive: "alone" }]);
  assert.equal(settled.job, LOAD_JOB);
  assert.equal(settled.seconds, 1400);
  assert.equal(jobFailed(settled), false);
  const results = settled.summary?.results ?? [];
  assert.equal(suiteCounts(results).flaky, 1);
  assert.deepEqual(results[0]?.firstAttempt, { seconds: undefined, reason: LATE, report: "beside.json" });
});

await test("a load job that fails beside others and alone stays failed", async () => {
  const { settled } = await rerun(outcome(LOAD_JOB, [failed]), (job) => [outcome(job, [{ ...failed, reason: "late again" }])]);
  assert.equal(jobFailed(settled), true);
  assert.equal(settled.summary?.results[0]?.reason, "late again");
  assert.equal(settled.summary.results[0].firstAttempt?.reason, LATE);
});

await test("an inconclusive run alone never rescues a failure, and two inconclusive runs prove nothing", async () => {
  const afterFailure = await rerun(outcome(LOAD_JOB, [failed]), (job) => [outcome(job, [inconclusive])]);
  assert.equal(jobFailed(afterFailure.settled), true);
  const twice = await rerun(outcome(LOAD_JOB, [inconclusive]), (job) => [outcome(job, [inconclusive])]);
  assert.equal(notProvenResults("load", [twice.settled]).length, 1);
});

await test("a problem while the servers connected stays failed, whatever a run alone reports", async () => {
  const start: SuiteResult = { scenario: "claimed-start", status: "failed", reason: "1 console problem(s)" };
  const onlyStart = await rerun(outcome(LOAD_JOB, [start, passed]), (job) => [outcome(job, [passed])]);
  assert.deepEqual(onlyStart.jobs, []);
  assert.equal(jobFailed(onlyStart.settled), true);
  const both = await rerun(outcome(LOAD_JOB, [start, failed]), (job) => [outcome(job, [passed])]);
  assert.equal(both.jobs.length, 1);
  assert.equal(jobFailed(both.settled), true);
  assert.deepEqual(both.settled.summary?.results[0], start);
  assert.equal(both.settled.summary.results[1]?.status, "passed");
});

await test("a scenario the run alone did not report keeps its failure", async () => {
  const { settled } = await rerun(outcome(LOAD_JOB, [failed]), (job) => [outcome(job, [])]);
  assert.equal(jobFailed(settled), true);
});

await test("a scenario that passed beside others but not alone takes the result from alone", async () => {
  const job: MatrixJob = { ...LOAD_JOB, scenarios: ["live-load", "live-raid"] };
  const raid: SuiteResult = { scenario: "live-raid", status: "passed", report: "beside.json" };
  const settledWith = async (alone: SuiteResult) => {
    const { settled } = await rerun(outcome(job, [failed, raid]), (again) => [outcome(again, [passed, alone])]);
    assert.deepEqual(settled.summary?.results[1], alone);
    return settled;
  };
  assert.equal(jobFailed(await settledWith({ ...raid, status: "failed", reason: LATE })), true);
  assert.equal(notProvenResults("load", [await settledWith({ ...raid, status: "inconclusive", reason: LATE })]).length, 1);
});

await test("a run alone that crashes, is interrupted, or never starts leaves the job unproven", async () => {
  const crashed = await rerun(outcome(LOAD_JOB, [inconclusive]), (job) => [outcome(job, [], { summary: null, exitCode: 1, crash: "no space left" })]);
  assert.equal(jobFailed(crashed.settled), true);
  assert.equal(crashed.settled.crash, "no space left");
  const unreported = await rerun(outcome(LOAD_JOB, [inconclusive]), (job) => [outcome(job, [], { summary: null })]);
  assert.equal(jobFailed(unreported.settled), true);
  const notStarted = await rerun(outcome(LOAD_JOB, [failed]), () => []);
  assert.equal(jobFailed(notStarted.settled), true);
});

await test("only load jobs that did not pass run again: no pass, no job that ran alone, and no job that was stopped", async () => {
  for (const first of [
    outcome(LOAD_JOB, [passed]),
    outcome({ ...LOAD_JOB, exclusive: "alone" }, [failed]),
    outcome({ ...LOAD_JOB, exclusive: null }, [failed]),
    outcome(LOAD_JOB, [failed], { timedOut: true }),
    outcome(LOAD_JOB, [], { summary: null, exitCode: 1 }),
  ]) {
    const { settled, jobs } = await rerun(first, () => []);
    assert.equal(settled, first);
    assert.deepEqual(jobs, []);
  }
});
