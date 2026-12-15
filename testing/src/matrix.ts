import { spawn, type ChildProcess } from "node:child_process";
import { createWriteStream, mkdirSync } from "node:fs";
import { join, relative } from "node:path";
import { z } from "zod";
import type { Logger } from "./lib/log";
import { HARNESS_LANE, HARNESS_ROOT, REPORTS_DIR } from "./lib/paths";
import { FABRIC_LINE_NAMES, type FabricLineName, type LineName } from "./lib/state";
import { writeJson, writeText } from "./lib/util";
import { scenarioByName } from "./scenarios/index";

export const MATRIX_TIERS = ["quick", "full", "ci", "fabric"] as const;
export type MatrixTier = (typeof MATRIX_TIERS)[number];

export function isMatrixTier(value: string): value is MatrixTier {
  return MATRIX_TIERS.some((tier) => tier === value);
}

type LaneName = "main" | "network";

function laneEnvironment(lane: LaneName): string {
  return HARNESS_LANE === null ? lane : `${HARNESS_LANE}-${lane}`;
}

interface MatrixJob {
  id: string;
  lane: LaneName;
  topology: string;
  line: string;
  scenarios: string[];
  flags: string[];
}

const QUICK_STANDALONE = ["smoke", "ban-kick", "whitelist", "mute-chat", "gui", "report", "command-errors", "alts", "panel-link-login", "console-allowlist", "reload-twice"];
const QUICK_NETWORK = ["network-members", "member-key-scope", "wrong-member-key", "command-errors"];
const CURRENT_LINES = ["latest", "1.21", "folia"] as const;
const FABRIC_EDGE_LINES: readonly FabricLineName[] = [...new Set([FABRIC_LINE_NAMES.at(0), FABRIC_LINE_NAMES.at(-1)].filter((line) => line !== undefined))];

interface DedicatedSetupJob {
  scenario: string;
  flags: string[];
}

const DEDICATED_SETUP_JOBS: readonly DedicatedSetupJob[] = [
  { scenario: "setup-no-console", flags: ["--defer-setup"] },
  { scenario: "setup-config-claim", flags: ["--defer-setup", "--admin-email", "owner@modl.test"] },
  { scenario: "setup-password-claim", flags: ["--defer-setup"] },
  { scenario: "hosted-import", flags: ["--defer-setup"] },
];

function dedicatedSetupJobs(line: LineName): MatrixJob[] {
  return DEDICATED_SETUP_JOBS.flatMap((setup) => {
    const scenario = scenarioByName(setup.scenario);
    if (scenario.lines && !scenario.lines.includes(line)) return [];
    return scenario.topologies.map((topology) => plannedJob(laneOf(topology), topology, line, [setup.scenario], setup.flags));
  });
}

function laneOf(topology: string): LaneName {
  return topology === "network" || topology === "network-bungee" ? "network" : "main";
}

function plannedJob(lane: LaneName, topology: string, line: string, scenarios: string[], flags: string[] = []): MatrixJob {
  const suffix = flags.length === 0 ? "" : `-${flags.filter((flag) => flag.startsWith("--")).map((flag) => flag.slice(2)).join("-")}`;
  const which = scenarios.length === 1 && scenarios[0] !== "all" ? `-${scenarios[0] ?? ""}` : "";
  return { id: `${topology}-${line}${which}${suffix}`, lane, topology, line, scenarios, flags };
}

function fullJobs(): MatrixJob[] {
  const jobs: MatrixJob[] = [];
  for (const line of CURRENT_LINES) {
    jobs.push(plannedJob("network", "network", line, ["all"], ["--defer-setup"]));
    jobs.push(plannedJob("network", "network-bungee", line, ["all"], ["--defer-setup"]));
    jobs.push(plannedJob("main", "standalone", line, ["all"], ["--defer-setup"]));
    jobs.push(plannedJob("main", "remote", line, ["all"], ["--defer-setup"]));
    jobs.push(plannedJob("main", "remote", line, ["all"], ["--backend", "compose", "--defer-setup"]));
    jobs.push(...dedicatedSetupJobs(line));
  }
  jobs.push(plannedJob("network", "network-bungee", "legacy", ["all"]));
  jobs.push(plannedJob("main", "remote", "legacy", ["all"]));
  jobs.push(plannedJob("main", "standalone", "latest", ["smoke"], ["--java", "27"]));
  return jobs;
}

function fabricJobs(): MatrixJob[] {
  const jobs: MatrixJob[] = [];
  for (const line of FABRIC_LINE_NAMES) {
    jobs.push(plannedJob("main", "standalone", line, ["all"], ["--defer-setup"]));
    jobs.push(...dedicatedSetupJobs(line));
  }
  for (const line of FABRIC_EDGE_LINES) {
    jobs.push(plannedJob("network", "network", line, ["all"], ["--defer-setup"]));
    jobs.push(plannedJob("main", "remote", line, ["all"], ["--defer-setup"]));
  }
  return jobs;
}

export function matrixJobs(tier: MatrixTier): MatrixJob[] {
  if (tier === "full") return fullJobs();
  if (tier === "fabric") return fabricJobs();
  if (tier === "ci") return [plannedJob("main", "standalone", "latest", QUICK_STANDALONE)];
  return [plannedJob("main", "standalone", "latest", QUICK_STANDALONE), plannedJob("network", "network", "latest", QUICK_NETWORK)];
}

const RESULT = z.object({
  scenario: z.string(),
  status: z.string(),
  reason: z.string().optional(),
  report: z.string().optional(),
  firstAttempt: z.object({ reason: z.string().optional(), report: z.string().optional() }).optional(),
});
const SUMMARY = z.object({
  ok: z.boolean(),
  interrupted: z.string().nullable(),
  passed: z.number(),
  failed: z.number(),
  skipped: z.number(),
  flaky: z.number().default(0),
  results: z.array(RESULT),
});

type JobSummary = z.infer<typeof SUMMARY>;

interface JobOutcome {
  job: MatrixJob;
  seconds: number;
  exitCode: number;
  timedOut: boolean;
  summary: JobSummary | null;
  log: string;
}

interface LaneResult {
  outcomes: JobOutcome[];
  notStarted: MatrixJob[];
}

const JOB_TIMEOUT_MS = 60 * 60_000;
const KILL_GRACE_MS = 120_000;
const running = new Set<ChildProcess>();

function jobFailed(outcome: JobOutcome): boolean {
  return outcome.exitCode !== 0 || outcome.timedOut || outcome.summary?.ok !== true;
}

function stopReason(outcome: JobOutcome): string | null {
  if (outcome.timedOut) return `timed out after ${String(JOB_TIMEOUT_MS / 60_000)} min`;
  if (typeof outcome.summary?.interrupted === "string") return `interrupted (exit ${String(outcome.exitCode)})`;
  if (outcome.exitCode !== 0 && outcome.summary?.ok === true) return `exited ${String(outcome.exitCode)}`;
  return null;
}

function parseSummary(stdout: string): JobSummary | null {
  const start = stdout.startsWith("{") ? 0 : stdout.lastIndexOf("\n{") + 1;
  if (start < 0 || stdout.charAt(start) !== "{") return null;
  try {
    const raw: unknown = JSON.parse(stdout.slice(start));
    const parsed = SUMMARY.safeParse(raw);
    return parsed.success ? parsed.data : null;
  } catch {
    return null;
  }
}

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

interface SignalForwarding {
  readonly stopping: AbortSignal;
  release(): void;
}

function forwardSignals(): SignalForwarding {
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

async function runLane(queue: readonly MatrixJob[], stopping: AbortSignal, outDir: string, logger: Logger): Promise<LaneResult> {
  const outcomes: JobOutcome[] = [];
  const notStarted: MatrixJob[] = [];
  for (const entry of queue) {
    if (stopping.aborted) {
      notStarted.push(entry);
      continue;
    }
    outcomes.push(await runJob(entry, outDir, logger));
  }
  return { outcomes, notStarted };
}

async function runJob(job: MatrixJob, outDir: string, logger: Logger): Promise<JobOutcome> {
  const log = join(outDir, `${job.id}.log`);
  const args = ["--import", "tsx", "src/cli.ts", "scenario", ...job.scenarios, "--up", job.topology, "--line", job.line, "--fresh", "--down", "--retry-failed", ...job.flags];
  const started = Date.now();
  logger.info(`[${job.lane}] ${job.id}: starting`);
  const stream = createWriteStream(log);
  let stdout = "";
  let timedOut = false;
  const exitCode = await new Promise<number>((resolve) => {
    const child = spawn(process.execPath, args, { cwd: HARNESS_ROOT, env: { ...process.env, MODL_TEST_LANE: laneEnvironment(job.lane) }, detached: true, stdio: ["ignore", "pipe", "pipe"] });
    running.add(child);
    const interrupt = setTimeout(() => {
      timedOut = true;
      stream.write(`\n[matrix] ${job.id} ran past ${String(JOB_TIMEOUT_MS / 60_000)} min; interrupting it\n`);
      child.kill("SIGINT");
    }, JOB_TIMEOUT_MS);
    const kill = setTimeout(() => child.kill("SIGKILL"), JOB_TIMEOUT_MS + KILL_GRACE_MS);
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
  const outcome: JobOutcome = { job, seconds, exitCode, timedOut, summary, log };
  const counts = summary ? `${String(summary.passed)} passed, ${String(summary.failed)} failed, ${String(summary.flaky)} flaky` : `exit ${String(exitCode)}`;
  const stopped = stopReason(outcome);
  logger.info(`[${job.lane}] ${job.id}: ${counts}${stopped === null ? "" : `, ${stopped}`} in ${String(seconds)} s`);
  return outcome;
}

function link(path: string | undefined): string {
  return path === undefined ? "" : ` ([report](${relative(REPORTS_DIR, path)}))`;
}

function markdown(tier: MatrixTier, outcomes: readonly JobOutcome[], notStarted: readonly MatrixJob[], seconds: number): string {
  const rows = outcomes.map((outcome) => {
    const summary = outcome.summary;
    const stopped = stopReason(outcome);
    const note = stopped === null ? "" : `, ${stopped}`;
    const counts = summary ? `${String(summary.passed)} | ${String(summary.failed)}${note} | ${String(summary.flaky)} | ${String(summary.skipped)}` : `- | ${stopped ?? `crashed (exit ${String(outcome.exitCode)})`} | - | -`;
    return `| ${outcome.job.id} | ${counts} | ${String(outcome.seconds)} s |`;
  });
  const notStartedRows = notStarted.map((job) => `| ${job.id} | - | not started | - | - | - |`);
  const stoppedJobs = outcomes.flatMap((outcome) => {
    const stopped = stopReason(outcome);
    if (outcome.summary === null || stopped === null) return [];
    const detail = outcome.summary.interrupted === null ? "" : `: ${outcome.summary.interrupted}`;
    return [`- **${outcome.job.id}** ${stopped}${detail}; see [its log](${relative(REPORTS_DIR, outcome.log)})`];
  });
  const failures = outcomes.flatMap((outcome) =>
    (outcome.summary?.results ?? []).filter((result) => result.status === "failed").map((result) => {
      const first = result.firstAttempt ? `; first attempt: ${result.firstAttempt.reason ?? "failed"}${link(result.firstAttempt.report)}` : "";
      return `- **${outcome.job.id} / ${result.scenario}**: ${result.reason ?? "no reason"}${link(result.report)}${first}`;
    }),
  );
  const crashed = outcomes.filter((outcome) => outcome.summary === null).map((outcome) => {
    const stopped = stopReason(outcome);
    return `- **${outcome.job.id}** did not report a summary${stopped === null ? "" : ` (${stopped})`}; see [its log](${relative(REPORTS_DIR, outcome.log)})`;
  });
  const flaky = outcomes.flatMap((outcome) =>
    (outcome.summary?.results ?? []).filter((result) => result.firstAttempt !== undefined && result.status === "passed").map((result) => `- ${outcome.job.id} / ${result.scenario}: first attempt ${result.firstAttempt?.reason ?? "failed"}${link(result.firstAttempt?.report)}`),
  );
  return [
    `# Scenario matrix (${tier})`,
    "",
    `${String(outcomes.length)} jobs in ${String(Math.round(seconds / 60))} min.`,
    ...(notStarted.length > 0 ? ["", `Interrupted: ${String(notStarted.length)} queued jobs were not started.`] : []),
    "",
    "| Job | Passed | Failed | Flaky | Skipped | Time |",
    "|---|---|---|---|---|---|",
    ...rows,
    ...notStartedRows,
    "",
    ...(failures.length + crashed.length + stoppedJobs.length > 0 ? ["## Failures", "", ...crashed, ...stoppedJobs, ...failures, ""] : []),
    ...(flaky.length > 0 ? ["## Flaky (passed on the second attempt)", "", ...flaky, ""] : []),
  ].join("\n");
}

export interface MatrixReport {
  ok: boolean;
  summary: string;
  jobs: number;
  failed: number;
  flaky: number;
  notStarted: number;
}

export async function runMatrix(tier: MatrixTier, lanes: number, logger: Logger): Promise<MatrixReport> {
  const outDir = join(REPORTS_DIR, "matrix", new Date().toISOString().replace(/[:.]/g, "-"));
  mkdirSync(outDir, { recursive: true });
  const jobs = matrixJobs(tier);
  const queues = new Map<LaneName, MatrixJob[]>();
  for (const entry of jobs) {
    const lane: LaneName = lanes <= 1 ? "main" : entry.lane;
    queues.set(lane, [...(queues.get(lane) ?? []), { ...entry, lane }]);
  }
  const started = Date.now();
  const signals = forwardSignals();
  const lanesDone = await Promise.all([...queues.values()].map(async (queue) => runLane(queue, signals.stopping, outDir, logger)));
  signals.release();
  const outcomes = lanesDone.flatMap((lane) => lane.outcomes);
  const notStartedIds = new Set(lanesDone.flatMap((lane) => lane.notStarted.map((job) => job.id)));
  const ordered = jobs.map((entry) => outcomes.find((outcome) => outcome.job.id === entry.id)).filter((outcome) => outcome !== undefined);
  const notStarted = jobs.filter((entry) => notStartedIds.has(entry.id));
  if (notStarted.length > 0) logger.info(`matrix interrupted: ${String(notStarted.length)} queued jobs were not started`);
  const summaryFile = join(outDir, "summary.md");
  writeText(summaryFile, markdown(tier, ordered, notStarted, (Date.now() - started) / 1000));
  writeJson(join(outDir, "summary.json"), {
    jobs: ordered.map((outcome) => ({ job: outcome.job, seconds: outcome.seconds, exitCode: outcome.exitCode, timedOut: outcome.timedOut, summary: outcome.summary })),
    notStarted: notStarted.map((job) => job.id),
  });
  const failed = ordered.filter(jobFailed).length;
  const flaky = ordered.reduce((total, outcome) => total + (outcome.summary?.flaky ?? 0), 0);
  if (process.env["GITHUB_ACTIONS"] === "true") {
    for (const outcome of ordered) {
      for (const result of outcome.summary?.results ?? []) {
        if (result.status === "passed" && result.firstAttempt) process.stdout.write(`::warning title=Flaky scenario::${outcome.job.id} / ${result.scenario} passed only on its second attempt: ${(result.firstAttempt.reason ?? "").replace(/\n/g, " ")}\n`);
      }
    }
  }
  return { ok: failed === 0 && notStarted.length === 0, summary: summaryFile, jobs: ordered.length, failed, flaky, notStarted: notStarted.length };
}
