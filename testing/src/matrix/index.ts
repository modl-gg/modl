import { mkdirSync } from "node:fs";
import { join } from "node:path";
import { cancellable } from "../lib/cancellation";
import { lineNamed } from "../lib/lines";
import type { Logger } from "../lib/log";
import { REPORTS_DIR } from "../lib/paths";
import { REPORT_RETENTION_MS, removeOlderThan } from "../lib/retention";
import { ScenarioTimings } from "../lib/scenario-timings";
import { errorMessage, writeJson, writeText } from "../lib/util";
import type { SuiteSummary } from "../scenarios/suite-summary";
import { estimatedCapacity, matrixCapacity, type CapacityRequest } from "./capacity";
import { installServers } from "./installs";
import { leftToLoadTier, matrixJobs, outsideEveryTier, type MatrixJob, type MatrixTier, type OutsideTiers } from "./plan";
import { flakyResults, inconclusiveResults, jobFailed, markdown, minutes, notCoveredNotice, notProvenResults } from "./report";
import { rerunAlone } from "./rerun";
import { forwardSignals, learnTimings, runJob, runPool } from "./run";
import { jobCpus, runsAlone, simulatedSeconds, startOrder } from "./schedule";

export { isMatrixTier, LOAD_TIER, MATRIX_TIERS } from "./plan";
export type { CapacityRequest } from "./capacity";

export interface MatrixPlan {
  tier: MatrixTier;
  notCovered: string | null;
  outsideEveryTier: OutsideTiers[];
  lanes: number | null;
  memoryBudgetMb: number | null;
  capacityUnknown: string | null;
  plannedMinutes: number | null;
  jobs: { id: string; scenarios: string[]; estimateMinutes: number; memoryMb: number; exclusive: MatrixJob["exclusive"]; runsAlone: boolean | null }[];
}

export async function planMatrix(tier: MatrixTier, request: CapacityRequest): Promise<MatrixPlan> {
  const estimate = await estimatedCapacity(request);
  const capacity = estimate.known ? estimate.capacity : null;
  const timings = ScenarioTimings.load();
  const jobs = startOrder(matrixJobs(tier, timings));
  return {
    tier,
    notCovered: notCoveredNotice(leftToLoadTier(tier, timings)),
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
  notCovered: string | null;
  summary: string;
  jobs: number;
  failed: number;
  flaky: number;
  inconclusive: number;
  notProven: number;
  knownBroken: number;
  notStarted: number;
}

export async function runMatrix(tier: MatrixTier, request: CapacityRequest, logger: Logger): Promise<MatrixReport> {
  const reports = join(REPORTS_DIR, "matrix");
  removeOlderThan(reports, REPORT_RETENTION_MS);
  const outDir = join(reports, new Date().toISOString().replace(/[:.]/g, "-"));
  mkdirSync(outDir, { recursive: true });
  const capacity = await matrixCapacity(request);
  const timings = ScenarioTimings.load();
  const jobs = matrixJobs(tier, timings);
  const notCovered = notCoveredNotice(leftToLoadTier(tier, timings));
  const plannedSeconds = simulatedSeconds(jobs, capacity);
  logger.info(`${String(jobs.length)} jobs on ${String(capacity.lanes)} lanes with ${String(capacity.memoryBudgetMb)} MB for containers, planned ${minutes(plannedSeconds)} min`);
  if (notCovered !== null) logger.warn(notCovered);
  const started = Date.now();
  const signals = forwardSignals();
  const prepare = async (line: MatrixJob["line"]) => lineNamed(line).paper.prepare(logger);
  await cancellable(signals.stopping, async () => installServers(jobs.map((job) => job.line), capacity.lanes, prepare, logger));
  const execute = async (job: MatrixJob, lane: number) => {
    const outcome = await runJob(job, lane, jobCpus(job, capacity), outDir, logger);
    try {
      learnTimings(timings, outcome);
    } catch (error) {
      logger.warn(`could not record the timings of ${job.id}: ${errorMessage(error)}`);
    }
    return outcome;
  };
  const pool = await runPool(jobs, capacity, signals.stopping, execute);
  const finished = jobs.map((entry) => pool.outcomes.find((outcome) => outcome.job === entry)).filter((outcome) => outcome !== undefined);
  const outcomes = await rerunAlone(finished, async (reruns) => {
    logger.warn(`running alone what did not pass beside other load jobs: ${reruns.map((job) => job.id).join(", ")}`);
    return (await runPool(reruns, capacity, signals.stopping, execute)).outcomes;
  });
  signals.release();
  const notStarted = jobs.filter((entry) => pool.notStarted.includes(entry));
  if (notStarted.length > 0) logger.info(`matrix interrupted: ${String(notStarted.length)} queued jobs were not started`);
  const summaryFile = join(outDir, "summary.md");
  writeText(summaryFile, markdown({ tier, notCovered, capacity, outcomes, notStarted, seconds: (Date.now() - started) / 1000, plannedSeconds }));
  writeJson(join(outDir, "summary.json"), {
    tier,
    notCovered,
    capacity,
    plannedSeconds: Math.round(plannedSeconds),
    jobs: outcomes.map((outcome) => ({ job: outcome.job, lane: outcome.lane, seconds: outcome.seconds, exitCode: outcome.exitCode, timedOut: outcome.timedOut, crash: outcome.crash, summary: outcome.summary })),
    notStarted: notStarted.map((job) => job.id),
  });
  const failed = outcomes.filter(jobFailed).length;
  const notProven = notProvenResults(tier, outcomes).length;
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
    ok: failed === 0 && notProven === 0 && notStarted.length === 0,
    notCovered,
    summary: summaryFile,
    jobs: outcomes.length,
    failed,
    flaky: total((summary) => summary.flaky),
    inconclusive: total((summary) => summary.inconclusive),
    notProven,
    knownBroken: total((summary) => summary.knownBroken),
    notStarted: notStarted.length,
  };
}
