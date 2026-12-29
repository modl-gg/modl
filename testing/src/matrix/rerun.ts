import { settleRetry, suiteVerdict, worthRetrying, type SuiteResult } from "../scenarios/framework/suite-summary";
import type { MatrixJob } from "./plan";
import { stopReason, type JobOutcome } from "./report";

function settledByRunAlone(job: MatrixJob, result: SuiteResult): boolean {
  return job.scenarios.includes(result.scenario) && worthRetrying(result);
}

function needsRunAlone(outcome: JobOutcome): boolean {
  const { job, summary } = outcome;
  return job.exclusive === "load" && stopReason(outcome) === null && (summary?.results ?? []).some((result) => settledByRunAlone(job, result));
}

function aloneAgain(job: MatrixJob): MatrixJob {
  return { ...job, id: `${job.id}-alone`, exclusive: "alone" };
}

function settledResult(job: MatrixJob, first: SuiteResult, again: SuiteResult | undefined): SuiteResult {
  if (again === undefined) return first;
  if (settledByRunAlone(job, first)) return settleRetry(first, again);
  const failsOnlyAlone = first.status !== "failed" && (again.status === "failed" || again.status === "inconclusive");
  return failsOnlyAlone ? again : first;
}

function settledResults(job: MatrixJob, first: readonly SuiteResult[], rerun: readonly SuiteResult[]): SuiteResult[] {
  const names = new Set(first.map((result) => result.scenario));
  const settled = first.map((result) => settledResult(job, result, rerun.find((candidate) => candidate.scenario === result.scenario)));
  return [...settled, ...rerun.filter((result) => !names.has(result.scenario))];
}

export function settledAlone(first: JobOutcome, rerun: JobOutcome): JobOutcome {
  const settled = { ...rerun, job: first.job, seconds: first.seconds + rerun.seconds };
  if (first.summary === null || rerun.summary?.interrupted !== null) {
    return { ...settled, summary: first.summary, exitCode: rerun.exitCode === 0 ? 1 : rerun.exitCode };
  }
  const results = settledResults(first.job, first.summary.results, rerun.summary.results);
  return { ...settled, summary: { ...rerun.summary, ...suiteVerdict(results, null, rerun.summary.teardown) } };
}

export async function rerunAlone(outcomes: readonly JobOutcome[], run: (jobs: readonly MatrixJob[]) => Promise<readonly JobOutcome[]>): Promise<JobOutcome[]> {
  const reruns = new Map(outcomes.filter(needsRunAlone).map((outcome) => [outcome, aloneAgain(outcome.job)]));
  if (reruns.size === 0) return [...outcomes];
  const finished = await run([...reruns.values()]);
  return outcomes.map((outcome) => {
    const job = reruns.get(outcome);
    const rerun = finished.find((candidate) => candidate.job === job);
    return rerun === undefined ? outcome : settledAlone(outcome, rerun);
  });
}
