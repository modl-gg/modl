import { mkdirSync } from "node:fs";
import { join } from "node:path";
import type { Logger } from "../lib/log";
import { REPORTS_DIR } from "../lib/paths";
import { ScenarioTimings } from "../lib/scenario-timings";
import { errorMessage, writeJson, writeText } from "../lib/util";
import type { SuiteSummary } from "../scenarios/suite-summary";
import { estimatedCapacity, matrixCapacity, type CapacityRequest } from "./capacity";
import { matrixJobs, type MatrixTier } from "./plan";
import { flakyResults, inconclusiveResults, jobFailed, markdown, minutes } from "./report";
import { forwardSignals, learnTimings, runJob, runPool } from "./run";
import { jobCpus, longestFirst, runsAlone, simulatedSeconds } from "./schedule";

export { isMatrixTier, MATRIX_TIERS } from "./plan";
export type { CapacityRequest } from "./capacity";

export interface MatrixPlan {
  tier: MatrixTier;
  lanes: number | null;
  memoryBudgetMb: number | null;
  capacityUnknown: string | null;
  plannedMinutes: number | null;
  jobs: { id: string; scenarios: string[]; estimateMinutes: number; memoryMb: number; runsAlone: boolean | null }[];
}

export async function planMatrix(tier: MatrixTier, request: CapacityRequest): Promise<MatrixPlan> {
  const estimate = await estimatedCapacity(request);
  const capacity = estimate.known ? estimate.capacity : null;
  const jobs = longestFirst(matrixJobs(tier, ScenarioTimings.load()));
  return {
    tier,
    lanes: estimate.known ? estimate.capacity.lanes : estimate.lanes,
    memoryBudgetMb: capacity?.memoryBudgetMb ?? null,
    capacityUnknown: estimate.known ? null : estimate.reason,
    plannedMinutes: capacity === null ? null : Math.round(simulatedSeconds(jobs, capacity) / 60),
    jobs: jobs.map((job) => ({
      id: job.id,
      scenarios: job.scenarios,
      estimateMinutes: Math.round(job.estimateSeconds / 6) / 10,
      memoryMb: job.memoryMb,
      runsAlone: job.exclusive ? true : capacity === null ? null : runsAlone(job, capacity),
    })),
  };
}

export interface MatrixReport {
  ok: boolean;
  summary: string;
  jobs: number;
  failed: number;
  flaky: number;
  inconclusive: number;
  knownBroken: number;
  notStarted: number;
}

export async function runMatrix(tier: MatrixTier, request: CapacityRequest, logger: Logger): Promise<MatrixReport> {
  const outDir = join(REPORTS_DIR, "matrix", new Date().toISOString().replace(/[:.]/g, "-"));
  mkdirSync(outDir, { recursive: true });
  const capacity = await matrixCapacity(request);
  const timings = ScenarioTimings.load();
  const jobs = matrixJobs(tier, timings);
  const plannedSeconds = simulatedSeconds(jobs, capacity);
  logger.info(`${String(jobs.length)} jobs on ${String(capacity.lanes)} lanes with ${String(capacity.memoryBudgetMb)} MB for containers, planned ${minutes(plannedSeconds)} min`);
  const started = Date.now();
  const signals = forwardSignals();
  const pool = await runPool(jobs, capacity, signals.stopping, async (job, lane) => {
    const outcome = await runJob(job, lane, jobCpus(job, capacity), outDir, logger);
    try {
      learnTimings(timings, outcome);
    } catch (error) {
      logger.warn(`could not record the timings of ${job.id}: ${errorMessage(error)}`);
    }
    return outcome;
  });
  signals.release();
  const outcomes = jobs.map((entry) => pool.outcomes.find((outcome) => outcome.job === entry)).filter((outcome) => outcome !== undefined);
  const notStarted = jobs.filter((entry) => pool.notStarted.includes(entry));
  if (notStarted.length > 0) logger.info(`matrix interrupted: ${String(notStarted.length)} queued jobs were not started`);
  const summaryFile = join(outDir, "summary.md");
  writeText(summaryFile, markdown({ tier, capacity, outcomes, notStarted, seconds: (Date.now() - started) / 1000, plannedSeconds }));
  writeJson(join(outDir, "summary.json"), {
    capacity,
    plannedSeconds: Math.round(plannedSeconds),
    jobs: outcomes.map((outcome) => ({ job: outcome.job, lane: outcome.lane, seconds: outcome.seconds, exitCode: outcome.exitCode, timedOut: outcome.timedOut, crash: outcome.crash, summary: outcome.summary })),
    notStarted: notStarted.map((job) => job.id),
  });
  const failed = outcomes.filter(jobFailed).length;
  const total = (count: (summary: SuiteSummary) => number) => outcomes.reduce((sum, outcome) => sum + (outcome.summary === null ? 0 : count(outcome.summary)), 0);
  if (process.env["GITHUB_ACTIONS"] === "true") {
    for (const { outcome, result } of flakyResults(outcomes)) {
      process.stdout.write(`::warning title=Flaky scenario::${outcome.job.id} / ${result.scenario} passed only on its second attempt: ${(result.firstAttempt?.reason ?? "").replace(/\n/g, " ")}\n`);
    }
    for (const { outcome, result } of inconclusiveResults(outcomes)) {
      process.stdout.write(`::warning title=Inconclusive scenario::${outcome.job.id} / ${result.scenario}: ${(result.reason ?? "").replace(/\n/g, " ")}\n`);
    }
  }
  return {
    ok: failed === 0 && notStarted.length === 0,
    summary: summaryFile,
    jobs: outcomes.length,
    failed,
    flaky: total((summary) => summary.flaky),
    inconclusive: total((summary) => summary.inconclusive),
    knownBroken: total((summary) => summary.knownBroken),
    notStarted: notStarted.length,
  };
}
