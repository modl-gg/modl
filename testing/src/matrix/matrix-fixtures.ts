import { suiteVerdict, type SuiteResult, type SuiteSummary } from "../scenarios/framework/suite-summary";
import type { MatrixJob } from "./plan";
import type { JobOutcome, MatrixRun } from "./report";

export function matrixJob(overrides: Partial<MatrixJob> = {}): MatrixJob {
  return {
    id: "standalone-latest",
    place: "standalone@latest",
    topology: "standalone",
    line: "latest",
    timingPlace: { topology: "standalone", line: "latest", variant: null },
    bootPlace: { topology: "standalone", line: "latest", variant: "claimed" },
    scenarios: ["smoke"],
    flags: [],
    estimateSeconds: 600,
    memoryMb: 3584,
    needsServerJar: false,
    exclusive: null,
    retryFailed: true,
    ...overrides,
  };
}

export function suiteSummary(results: SuiteResult[], overrides: Partial<SuiteSummary> = {}): SuiteSummary {
  return { topology: "standalone", line: "latest", ...suiteVerdict(results, null, { clean: true }), bootProblems: [], uncleanStops: [], memory: [], ...overrides };
}

export function jobOutcome(job: MatrixJob, results: SuiteResult[], overrides: Partial<JobOutcome> = {}): JobOutcome {
  const summary = suiteSummary(results);
  return { job, lane: 0, seconds: 600, exitCode: summary.ok ? 0 : 1, timedOut: false, summary, log: null, crash: null, inputsUnchanged: true, ...overrides };
}

export function matrixRun(outcomes: readonly JobOutcome[], overrides: Partial<MatrixRun> = {}): MatrixRun {
  return {
    tiers: ["full"],
    startedAt: new Date("2026-12-26T08:00:00.000Z"),
    finished: true,
    partial: false,
    notCovered: null,
    capacity: { lanes: 1, memoryBudgetMb: 8000, cpus: 4 },
    jobs: outcomes.map((outcome) => outcome.job),
    outcomes,
    carried: [],
    seconds: 600,
    plannedSeconds: 600,
    ...overrides,
  };
}
