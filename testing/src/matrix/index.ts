import { mkdirSync } from "node:fs";
import { join } from "node:path";
import { cancellable } from "../lib/cancellation";
import { lineNamed } from "../lib/server/lines";
import type { Logger } from "../lib/log";
import { REPORTS_DIR } from "../lib/paths";
import { REPORT_RETENTION_MS, removeOlderThan } from "../lib/retention";
import { ScenarioTimings } from "./scenario-timings";
import { errorMessage } from "../lib/util";
import { isFlaky, type SuiteSummary } from "../scenarios/framework/suite-summary";
import { requireBuiltFiles } from "./built-files";
import { estimatedCapacity, matrixCapacity, type CapacityRequest } from "./capacity";
import { installServers } from "./installs";
import { outsideEveryTier, type MatrixJob, type MatrixTier, type OutsideTiers } from "./plan";
import { flakyResults, inconclusiveResults, jobFailed, jobsWithoutOutcome, minutes, notProvenResults, type JobOutcome } from "./report";
import { rerunAlone } from "./rerun";
import { forwardSignals, learnTimings, runJob, runPool } from "./run";
import { RunInputs } from "./run-inputs";
import { loadSavedRuns, saveRun } from "./saved-runs";
import { jobCpus, runsAlone, simulatedSeconds, startOrder } from "./schedule";
import { selectJobs, type MatrixHistory, type MatrixRequest } from "./selection";

export { COVERED_TIERS, LOAD_TIER, MATRIX_TIERS } from "./plan";
export { ALL_TIERS, matrixRequest } from "./selection";

const MATRIX_REPORTS_DIR = join(REPORTS_DIR, "matrix");

export interface MatrixPlan {
  tiers: readonly MatrixTier[];
  partial: boolean;
  notCovered: string | null;
  carried: number;
  outsideEveryTier: OutsideTiers[];
  lanes: number | null;
  memoryBudgetMb: number | null;
  capacityUnknown: string | null;
  plannedMinutes: number | null;
  jobs: { id: string; scenarios: string[]; estimateMinutes: number; memoryMb: number; exclusive: MatrixJob["exclusive"]; runsAlone: boolean | null }[];
}

function savedHistory(request: MatrixRequest, inputs: string | null): MatrixHistory {
  const now = Date.now();
  return { runs: request.savedResults === null ? [] : loadSavedRuns(MATRIX_REPORTS_DIR, now), inputs, now };
}

export async function planMatrix(request: MatrixRequest, capacityRequest: CapacityRequest, logger: Logger): Promise<MatrixPlan> {
  const inputs = request.savedResults === "carry-passes" ? (await RunInputs.capture(logger)).fingerprint : null;
  const selected = selectJobs(request, ScenarioTimings.load(), savedHistory(request, inputs));
  const estimate = await estimatedCapacity(capacityRequest);
  const capacity = estimate.known ? estimate.capacity : null;
  const jobs = startOrder(selected.jobs);
  return {
    tiers: request.tiers,
    partial: selected.partial,
    notCovered: selected.notCovered,
    carried: selected.carried.length,
    outsideEveryTier: outsideEveryTier(),
    lanes: estimate.known ? estimate.capacity.lanes : estimate.lanes,
    memoryBudgetMb: capacity?.memoryBudgetMb ?? null,
    capacityUnknown: estimate.known ? null : estimate.reason,
    plannedMinutes: capacity === null ? null : Math.round(simulatedSeconds(jobs, capacity) / 60),
    jobs: jobs.map((job) => ({
      id: job.id,
      scenarios: job.scenarios,
      estimateMinutes: Math.round(job.estimateSeconds / 6) / 10,
      memoryMb: job.memoryMb,
      exclusive: job.exclusive,
      runsAlone: job.exclusive === "alone" ? true : capacity === null ? null : runsAlone(job, capacity),
    })),
  };
}

export interface MatrixReport {
  ok: boolean;
  partial: boolean;
  notCovered: string | null;
  summary: string;
  jobs: number;
  carried: number;
  failed: number;
  flaky: number;
  inconclusive: number;
  notProven: number;
  knownBroken: number;
  notStarted: number;
}

function annotateGitHub(outcomes: readonly JobOutcome[]): void {
  for (const { outcome, result } of flakyResults(outcomes)) {
    process.stdout.write(`::warning title=Flaky scenario::${outcome.job.id} / ${result.scenario} passed only on its second attempt: ${(result.firstAttempt?.reason ?? "").replace(/\n/g, " ")}\n`);
  }
  for (const { outcome, result } of inconclusiveResults(outcomes)) {
    process.stdout.write(`::warning title=Inconclusive scenario::${outcome.job.id} / ${result.scenario}: ${(result.reason ?? "").replace(/\n/g, " ")}\n`);
  }
}

export async function runMatrix(request: MatrixRequest, capacityRequest: CapacityRequest, logger: Logger): Promise<MatrixReport> {
  removeOlderThan(MATRIX_REPORTS_DIR, REPORT_RETENTION_MS);
  const timings = ScenarioTimings.load();
  const inputs = await RunInputs.capture(logger);
  const { jobs, partial, notCovered, carried } = selectJobs(request, timings, savedHistory(request, inputs.fingerprint));
  requireBuiltFiles(jobs);
  const capacity = await matrixCapacity(capacityRequest);
  const plannedSeconds = simulatedSeconds(jobs, capacity);
  logger.info(`${String(jobs.length)} jobs on ${String(capacity.lanes)} lanes with ${String(capacity.memoryBudgetMb)} MB for containers, planned ${minutes(plannedSeconds)} min`);
  if (notCovered !== null) logger.warn(notCovered);
  if (carried.length > 0) logger.info(`${String(carried.length)} passes carried over from earlier runs on the same inputs`);
  const startedAt = new Date();
  const outDir = join(MATRIX_REPORTS_DIR, startedAt.toISOString().replace(/[:.]/g, "-"));
  mkdirSync(outDir, { recursive: true });
  const save = (outcomes: readonly JobOutcome[], finished: boolean) => saveRun(outDir, {
    tiers: request.tiers, startedAt, finished, partial, notCovered, capacity, jobs, outcomes, carried, seconds: (Date.now() - startedAt.getTime()) / 1000, plannedSeconds,
  }, inputs.fingerprint);
  const saveProgress = (outcomes: readonly JobOutcome[]) => {
    try {
      save(outcomes, false);
    } catch (error) {
      logger.warn(`could not save the results so far: ${errorMessage(error)}`);
    }
  };
  save([], false);
  const signals = forwardSignals();
  const prepare = async (line: MatrixJob["line"]) => lineNamed(line).paper.prepare(logger);
  await cancellable(signals.stopping, async () => installServers(jobs.map((job) => job.line), capacity.lanes, prepare, logger));
  const execute = async (job: MatrixJob, lane: number): Promise<JobOutcome> => {
    const outcome = await runJob(job, lane, jobCpus(job, capacity), outDir, logger);
    try {
      learnTimings(timings, outcome);
    } catch (error) {
      logger.warn(`could not record the timings of ${job.id}: ${errorMessage(error)}`);
    }
    return { ...outcome, inputsUnchanged: await inputs.unchanged() };
  };
  const pool = await runPool(jobs, capacity, signals.stopping, execute, saveProgress);
  const finished = jobs.map((entry) => pool.outcomes.find((outcome) => outcome.job === entry)).filter((outcome) => outcome !== undefined);
  const outcomes = await rerunAlone(finished, async (reruns) => {
    logger.warn(`running alone what did not pass beside other load jobs: ${reruns.map((job) => job.id).join(", ")}`);
    return (await runPool(reruns, capacity, signals.stopping, execute)).outcomes;
  });
  signals.release();
  const notStarted = jobsWithoutOutcome({ jobs, outcomes }).length;
  if (notStarted > 0) logger.info(`matrix interrupted: ${String(notStarted)} queued jobs were not started`);
  const summary = save(outcomes, true);
  const failed = outcomes.filter(jobFailed).length;
  const notProven = notProvenResults(request.tiers, outcomes).length;
  const total = (count: (suite: SuiteSummary) => number) => outcomes.reduce((sum, outcome) => sum + (outcome.summary === null ? 0 : count(outcome.summary)), 0);
  if (process.env["GITHUB_ACTIONS"] === "true") annotateGitHub(outcomes);
  return {
    ok: failed === 0 && notProven === 0 && notStarted === 0,
    partial,
    notCovered,
    summary,
    jobs: outcomes.length,
    carried: carried.length,
    failed,
    flaky: total((suite) => suite.flaky) + carried.filter(({ result }) => isFlaky(result)).length,
    inconclusive: total((suite) => suite.inconclusive),
    notProven,
    knownBroken: total((suite) => suite.knownBroken),
    notStarted,
  };
}
