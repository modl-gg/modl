import { spawn, type ChildProcess } from "node:child_process";
import { createWriteStream } from "node:fs";
import { join } from "node:path";
import { HARNESS_SLOT } from "../lib/docker/host-slot";
import type { Logger } from "../lib/log";
import { HARNESS_LANE, HARNESS_ROOT } from "../lib/paths";
import type { ScenarioTimings } from "./scenario-timings";
import { errorMessage } from "../lib/util";
import type { MatrixJob } from "./plan";
import { jobTimeoutMs, minutes, outcomeCounts, parseSummary, stopReason, type JobOutcome, type JobRun } from "./report";
import { activeJob, nextJobIndex, startOrder, type ActiveJob, type Capacity } from "./schedule";

const KILL_GRACE_MS = 120_000;
const running = new Set<ChildProcess>();

const FORWARDED_SIGNALS = [
  { received: "SIGINT", forwarded: "SIGINT" },
  { received: "SIGTERM", forwarded: "SIGTERM" },
  { received: "SIGHUP", forwarded: "SIGTERM" },
] as const;

function signalJobs(signal: NodeJS.Signals): void {
  for (const child of running) child.kill(signal);
}

function stopJobsNotYetStopping(): void {
  for (const child of running) {
    if (!child.killed) child.kill("SIGTERM");
  }
}

export interface SignalForwarding {
  readonly stopping: AbortSignal;
  release(): void;
}

export function forwardSignals(): SignalForwarding {
  const stop = new AbortController();
  const listeners = FORWARDED_SIGNALS.map(({ received, forwarded }) => {
    const listener = () => {
      stop.abort(received);
      signalJobs(forwarded);
    };
    process.on(received, listener);
    return { received, listener };
  });
  process.on("exit", stopJobsNotYetStopping);
  return {
    stopping: stop.signal,
    release: () => {
      for (const { received, listener } of listeners) process.off(received, listener);
      process.off("exit", stopJobsNotYetStopping);
    },
  };
}

export interface PoolResult {
  outcomes: JobOutcome[];
  notStarted: MatrixJob[];
}

type JobRunner = (job: MatrixJob, lane: number) => Promise<JobOutcome>;

async function settledRun(job: MatrixJob, lane: number, run: JobRunner): Promise<JobOutcome> {
  const started = Date.now();
  try {
    return await run(job, lane);
  } catch (error) {
    return { job, lane, seconds: Math.round((Date.now() - started) / 1000), exitCode: 1, timedOut: false, summary: null, log: null, crash: errorMessage(error), inputsUnchanged: false };
  }
}

export async function runPool(
  jobs: readonly MatrixJob[], capacity: Capacity, stopping: AbortSignal, run: JobRunner, onOutcome: (outcomes: readonly JobOutcome[]) => void = () => undefined,
): Promise<PoolResult> {
  const pending = startOrder(jobs);
  const freeLanes = Array.from({ length: capacity.lanes }, (_, index) => HARNESS_SLOT + index);
  const active = new Map<number, Promise<void>>();
  const admitted = new Map<number, ActiveJob>();
  const outcomes: JobOutcome[] = [];
  const startedAt = Date.now();
  const elapsed = () => (Date.now() - startedAt) / 1000;
  const start = (job: MatrixJob, lane: number) => {
    admitted.set(lane, activeJob(job, elapsed()));
    const finished = async () => {
      try {
        outcomes.push(await settledRun(job, lane, run));
        onOutcome(outcomes);
      } finally {
        admitted.delete(lane);
        active.delete(lane);
        freeLanes.push(lane);
        freeLanes.sort((left, right) => left - right);
      }
    };
    active.set(lane, finished());
  };
  for (;;) {
    while (!stopping.aborted) {
      const lane = freeLanes.at(0);
      const index = lane === undefined ? -1 : nextJobIndex(pending, [...admitted.values()], elapsed(), capacity);
      const [job] = index < 0 ? [] : pending.splice(index, 1);
      if (job === undefined || lane === undefined) break;
      freeLanes.shift();
      start(job, lane);
    }
    if (active.size === 0) break;
    await Promise.race(active.values());
  }
  return { outcomes, notStarted: pending };
}

function laneName(lane: number): string {
  const name = `slot${String(lane)}`;
  return HARNESS_LANE === null ? name : `${HARNESS_LANE}-${name}`;
}

export function jobArguments(job: MatrixJob): string[] {
  return ["scenario", ...job.scenarios, "--up", job.topology, "--line", job.line, "--fresh", "--down", ...(job.retryFailed ? ["--retry-failed"] : []), ...job.flags];
}

export async function runJob(job: MatrixJob, lane: number, cpus: number, outDir: string, logger: Logger): Promise<JobRun> {
  const log = join(outDir, `${job.id}.log`);
  const args = ["--import", "tsx", "src/cli.ts", ...jobArguments(job)];
  const timeoutMs = jobTimeoutMs(job);
  const started = Date.now();
  logger.info(`[lane ${String(lane)}] ${job.id}: starting (about ${String(Math.round(job.estimateSeconds / 60))} min)`);
  const stream = createWriteStream(log);
  let stdout = "";
  let timedOut = false;
  const exitCode = await new Promise<number>((resolve) => {
    const child = spawn(process.execPath, args, {
      cwd: HARNESS_ROOT,
      env: { ...process.env, MODL_TEST_LANE: laneName(lane), MODL_TEST_SLOT: String(lane), MODL_TEST_CPUS: String(cpus) },
      detached: true,
      stdio: ["ignore", "pipe", "pipe"],
    });
    running.add(child);
    const interrupt = setTimeout(() => {
      timedOut = true;
      stream.write(`\n[matrix] ${job.id} ran past ${minutes(timeoutMs / 1000)} min; interrupting it\n`);
      child.kill("SIGINT");
    }, timeoutMs);
    const kill = setTimeout(() => child.kill("SIGKILL"), timeoutMs + KILL_GRACE_MS);
    child.stdout.on("data", (chunk: Buffer) => {
      stdout += chunk.toString("utf8");
      stream.write(chunk);
    });
    child.stderr.pipe(stream, { end: false });
    const finish = (code: number) => {
      clearTimeout(interrupt);
      clearTimeout(kill);
      running.delete(child);
      resolve(code);
    };
    child.on("error", (error) => {
      stream.write(`\n[matrix] ${job.id} could not start: ${error.message}\n`);
      finish(1);
    });
    child.on("close", (code) => {
      finish(code ?? 1);
    });
  });
  stream.end();
  const seconds = Math.round((Date.now() - started) / 1000);
  const summary = parseSummary(stdout);
  const outcome: JobRun = { job, lane, seconds, exitCode, timedOut, summary, log, crash: null };
  const counts = summary ? outcomeCounts(summary) : `exit ${String(exitCode)}`;
  const stopped = stopReason(outcome);
  logger.info(`[lane ${String(lane)}] ${job.id}: ${counts}${stopped === null ? "" : `, ${stopped}`} in ${String(seconds)} s`);
  return outcome;
}

type TimingRecorder = Pick<ScenarioTimings, "recordScenario" | "recordBoot" | "save">;

export function learnTimings(timings: TimingRecorder, outcome: JobRun): void {
  const summary = outcome.summary;
  if (summary === null || outcome.timedOut || summary.interrupted !== null) return;
  let scenarioSeconds = 0;
  for (const result of summary.results) {
    if (result.seconds === undefined) continue;
    scenarioSeconds += result.seconds;
    if (result.status === "passed") timings.recordScenario(result.scenario, outcome.job.timingPlace, result.seconds);
  }
  const everyFirstAttemptPassed = summary.results.every((result) => result.status === "passed" && result.firstAttempt === undefined);
  if (everyFirstAttemptPassed && scenarioSeconds > 0) timings.recordBoot(outcome.job.bootPlace, Math.max(0, outcome.seconds - scenarioSeconds));
  timings.save();
}
