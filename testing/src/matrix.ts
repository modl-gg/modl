import { spawn, type ChildProcess } from "node:child_process";
import { createWriteStream, mkdirSync } from "node:fs";
import { join, relative } from "node:path";
import { z } from "zod";
import { SetupPhases } from "./lib/contract";
import { dockerResources } from "./lib/docker";
import { HARNESS_SLOT, HARNESS_SLOTS } from "./lib/host-slot";
import { upOptions, type UpRequest } from "./lib/inspect";
import type { Logger } from "./lib/log";
import { HARNESS_LANE, HARNESS_ROOT, REPORTS_DIR } from "./lib/paths";
import { ScenarioTimings, type TimingPlace } from "./lib/scenario-timings";
import { FABRIC_LINE_NAMES, type LineName, type TopologyName, type UpOptions } from "./lib/state";
import { corePlatform, dataHost, topologyMemoryMegabytes } from "./lib/topologies/index";
import { errorMessage, writeJson, writeText } from "./lib/util";
import { notApplicableReason, type Scenario } from "./scenarios/framework";
import { SCENARIOS } from "./scenarios/index";
import { setupWizard } from "./scenarios/setup";

export const MATRIX_TIERS = ["quick", "full", "ci", "fabric"] as const;
export type MatrixTier = (typeof MATRIX_TIERS)[number];

export function isMatrixTier(value: string): value is MatrixTier {
  return MATRIX_TIERS.some((tier) => tier === value);
}

type StageRequest = Omit<UpRequest, "topology" | "line" | "fresh">;

interface Stage {
  topology: TopologyName;
  line: LineName;
  request: StageRequest;
  scenarios: readonly string[] | null;
}

interface TierPlan {
  reference: LineName;
  stages: readonly Stage[];
}

interface MatrixJob {
  id: string;
  topology: TopologyName;
  line: LineName;
  timingPlace: TimingPlace;
  scenarios: string[];
  flags: string[];
  estimateSeconds: number;
  memoryMb: number;
}

const QUICK_STANDALONE = ["smoke", "ban-kick", "whitelist", "mute-chat", "gui", "report", "command-errors", "alts", "panel-link-login", "console-allowlist", "reload-twice"];
const QUICK_NETWORK = ["network-members", "member-key-scope", "wrong-member-key", "command-errors"];
const CURRENT_LINES: readonly LineName[] = ["latest", "1.21", "folia"];
const PAPER_TOPOLOGIES: readonly TopologyName[] = ["standalone", "network", "network-bungee", "remote"];
const REFERENCE_LINE: LineName = "latest";
const PRESET_OWNER = "owner@modl.test";
const DEFERRED: StageRequest = { deferSetup: true };
const SHARD_TARGET_SECONDS = 600;
const MAX_LANES = 5;
const CPUS_PER_LANE = 2;
const DOCKER_RESERVED_MB = 1024;
const JOB_HEADROOM_MB = 512;

function covered(topology: TopologyName, line: LineName, request: StageRequest): Stage {
  return { topology, line, request, scenarios: null };
}

function listed(topology: TopologyName, line: LineName, request: StageRequest, scenarios: readonly string[]): Stage {
  return { topology, line, request, scenarios };
}

function fullPlan(): TierPlan {
  const stages: Stage[] = CURRENT_LINES.flatMap((line) => PAPER_TOPOLOGIES.map((topology) => covered(topology, line, DEFERRED)));
  stages.push(covered("remote", REFERENCE_LINE, { ...DEFERRED, backend: "compose" }));
  stages.push(covered("network-bungee", "legacy", {}), covered("remote", "legacy", {}));
  stages.push(listed("standalone", REFERENCE_LINE, { java: "27" }, ["smoke"]));
  return { reference: REFERENCE_LINE, stages };
}

function fabricPlan(): TierPlan {
  const oldest = FABRIC_LINE_NAMES.at(0);
  const newest = FABRIC_LINE_NAMES.at(-1);
  if (oldest === undefined || newest === undefined) throw new Error("no Fabric lines are defined");
  const stages: Stage[] = FABRIC_LINE_NAMES.map((line) => covered("standalone", line, DEFERRED));
  for (const line of new Set([oldest, newest])) stages.push(covered("network", line, DEFERRED), covered("remote", line, DEFERRED));
  return { reference: newest, stages };
}

function tierPlan(tier: MatrixTier): TierPlan {
  switch (tier) {
    case "full":
      return fullPlan();
    case "fabric":
      return fabricPlan();
    case "ci":
      return { reference: REFERENCE_LINE, stages: [listed("standalone", REFERENCE_LINE, {}, QUICK_STANDALONE)] };
    case "quick":
      return { reference: REFERENCE_LINE, stages: [listed("standalone", REFERENCE_LINE, {}, QUICK_STANDALONE), listed("network", REFERENCE_LINE, {}, QUICK_NETWORK)] };
  }
}

function stageOptions(stage: Stage, request: StageRequest = stage.request): UpOptions {
  return upOptions({ ...request, topology: stage.topology, line: stage.line });
}

function stageFlags(request: StageRequest): string[] {
  return [
    ...(request.deferSetup === true ? ["--defer-setup"] : []),
    ...(request.backend === undefined ? [] : ["--backend", request.backend]),
    ...(request.adminEmail === undefined || request.adminEmail === null ? [] : ["--admin-email", request.adminEmail]),
    ...(request.java === undefined ? [] : ["--java", request.java]),
  ];
}

function requestNames(request: StageRequest): string[] {
  return [
    ...(request.backend === undefined ? [] : [`backend-${request.backend}`]),
    ...(request.java === undefined ? [] : [`java${request.java}`]),
    ...(request.deferSetup === true ? ["defer-setup"] : []),
    ...(request.adminEmail === undefined || request.adminEmail === null ? [] : ["admin-email"]),
  ];
}

function jobId(stage: Stage, request: StageRequest, detail: string | null): string {
  return [stage.topology, stage.line, ...(detail === null ? [] : [detail]), ...requestNames(request)].join("-");
}

function timingPlace(stage: Stage, request: StageRequest): TimingPlace {
  const variant = [...(request.backend === undefined ? [] : [request.backend]), ...(request.java === undefined ? [] : [`java${request.java}`])].join("+");
  return { topology: stage.topology, line: stage.line, variant: variant === "" ? null : variant };
}

function isDedicatedSetup(scenario: Scenario): boolean {
  return scenario.setupPhase !== undefined && scenario !== setupWizard;
}

function dedicatedRequest(stage: Stage, scenario: Scenario): StageRequest {
  return scenario.setupPhase === SetupPhases.ownerSignIn ? { ...stage.request, adminEmail: PRESET_OWNER } : stage.request;
}

function placeOf(stage: Stage): string {
  return [stage.topology, stage.line, ...requestNames(stage.request)].join("@");
}

function placeGroup(scenario: Scenario, stage: Stage, options: UpOptions): string {
  const topologies = scenario.coverage?.topologies ?? "every";
  switch (topologies) {
    case "every":
      return placeOf(stage);
    case "one-per-core-platform":
      return corePlatform(options);
    case "one-per-backend":
      return `${stage.line}@${dataHost(options)}`;
    case "one":
      return stage.line;
  }
}

function coveredPlaces(scenario: Scenario, plan: TierPlan, candidates: readonly Stage[], request: (stage: Stage) => StageRequest): Set<string> {
  const chosen = new Map<string, Stage>();
  for (const stage of candidates) {
    if (scenario.coverage?.lines === "reference" && stage.line !== plan.reference) continue;
    const options = stageOptions(stage, request(stage));
    if (notApplicableReason(scenario, options) !== null) continue;
    const group = placeGroup(scenario, stage, options);
    const current = chosen.get(group);
    if (current === undefined || scenario.topologies.indexOf(stage.topology) < scenario.topologies.indexOf(current.topology)) chosen.set(group, stage);
  }
  return new Set([...chosen.values()].map(placeOf));
}

class JobPlanner {
  private readonly plan: TierPlan;
  private readonly timings: ScenarioTimings;
  private readonly coveredStages: readonly Stage[];
  private readonly deferredStages: readonly Stage[];

  constructor(plan: TierPlan, timings: ScenarioTimings) {
    this.plan = plan;
    this.timings = timings;
    this.coveredStages = plan.stages.filter((stage) => stage.scenarios === null);
    this.deferredStages = this.coveredStages.filter((stage) => stage.request.deferSetup === true);
  }

  jobs(): MatrixJob[] {
    this.requireEveryScenarioPlaced();
    return [...this.plan.stages.flatMap((stage) => this.stageJobs(stage)), ...this.dedicatedSetupJobs()];
  }

  private requireEveryScenarioPlaced(): void {
    const unplaced = SCENARIOS.filter((scenario) => {
      if (scenario === setupWizard) return false;
      const dedicated = isDedicatedSetup(scenario);
      const candidates = dedicated ? this.deferredStages : this.coveredStages;
      const request = (stage: Stage) => (dedicated ? dedicatedRequest(stage, scenario) : stage.request);
      const applicable = candidates.some((stage) => notApplicableReason(scenario, stageOptions(stage, request(stage))) === null);
      return applicable && coveredPlaces(scenario, this.plan, candidates, request).size === 0;
    });
    if (unplaced.length > 0) throw new Error(`these scenarios apply to the plan but its coverage gives them no place: ${unplaced.map((scenario) => scenario.name).join(", ")}`);
  }

  private stageJobs(stage: Stage): MatrixJob[] {
    if (stage.scenarios !== null) return [this.job(stage, stage.request, [...stage.scenarios], null)];
    const options = stageOptions(stage);
    const place = placeOf(stage);
    const pool = SCENARIOS.filter((scenario) => scenario.setupPhase === undefined && coveredPlaces(scenario, this.plan, this.coveredStages, (candidate) => candidate.request).has(place));
    const lead = options.deferSetup && notApplicableReason(setupWizard, options) === null ? [setupWizard.name] : [];
    const parts = this.parts(pool, timingPlace(stage, stage.request));
    return parts.map((part, index) => this.job(stage, stage.request, [...lead, ...part.map((scenario) => scenario.name)], parts.length === 1 ? null : `part${String(index + 1)}`));
  }

  private dedicatedSetupJobs(): MatrixJob[] {
    return SCENARIOS.filter(isDedicatedSetup).flatMap((scenario) => {
      const places = coveredPlaces(scenario, this.plan, this.deferredStages, (stage) => dedicatedRequest(stage, scenario));
      return this.deferredStages.filter((stage) => places.has(placeOf(stage))).map((stage) => this.job(stage, dedicatedRequest(stage, scenario), [scenario.name], scenario.name));
    });
  }

  private parts(pool: readonly Scenario[], place: TimingPlace): Scenario[][] {
    const seconds = (scenario: Scenario) => this.timings.scenarioSeconds(scenario.name, place);
    const total = pool.reduce((sum, scenario) => sum + seconds(scenario), 0);
    const parts = Array.from({ length: Math.max(1, Math.ceil(total / SHARD_TARGET_SECONDS)) }, () => ({ seconds: 0, scenarios: new Array<Scenario>() }));
    const byLength = [...pool].sort((left, right) => seconds(right) - seconds(left) || left.name.localeCompare(right.name));
    for (const scenario of byLength) {
      const lightest = parts.reduce((best, part) => (part.seconds < best.seconds ? part : best));
      lightest.scenarios.push(scenario);
      lightest.seconds += seconds(scenario);
    }
    const order = (scenario: Scenario) => pool.indexOf(scenario);
    return parts.map((part) => part.scenarios.sort((left, right) => order(left) - order(right)));
  }

  private job(stage: Stage, request: StageRequest, scenarios: string[], detail: string | null): MatrixJob {
    const place = timingPlace(stage, request);
    const estimateSeconds = this.timings.bootSeconds(place) + scenarios.reduce((sum, name) => sum + this.timings.scenarioSeconds(name, place), 0);
    return {
      id: jobId(stage, request, detail),
      topology: stage.topology,
      line: stage.line,
      timingPlace: place,
      scenarios,
      flags: stageFlags(request),
      estimateSeconds: Math.round(estimateSeconds),
      memoryMb: topologyMemoryMegabytes(stageOptions(stage, request)) + JOB_HEADROOM_MB,
    };
  }
}

function matrixJobs(tier: MatrixTier, timings: ScenarioTimings): MatrixJob[] {
  return new JobPlanner(tierPlan(tier), timings).jobs();
}

const RESULT = z.object({
  scenario: z.string(),
  status: z.string(),
  seconds: z.number().optional(),
  reason: z.string().optional(),
  report: z.string().optional(),
  firstAttempt: z.object({ seconds: z.number().optional(), reason: z.string().optional(), report: z.string().optional() }).optional(),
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
  lane: number;
  seconds: number;
  exitCode: number;
  timedOut: boolean;
  summary: JobSummary | null;
  log: string | null;
  crash: string | null;
}

interface Capacity {
  lanes: number;
  memoryBudgetMb: number;
}

const JOB_TIMEOUT_MS = 60 * 60_000;
const KILL_GRACE_MS = 120_000;
const running = new Set<ChildProcess>();

function jobFailed(outcome: JobOutcome): boolean {
  return outcome.exitCode !== 0 || outcome.timedOut || outcome.summary?.ok !== true;
}

function stopReason(outcome: JobOutcome): string | null {
  if (outcome.crash !== null) return `the matrix could not run it: ${outcome.crash}`;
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

function longestFirst(jobs: readonly MatrixJob[]): MatrixJob[] {
  return [...jobs].sort((left, right) => right.estimateSeconds - left.estimateSeconds);
}

interface ActiveJob {
  memoryMb: number;
  endsAt: number;
  estimateSeconds: number;
}

const OVERRUN_GRACE_SECONDS = 60;
const OVERRUN_SHARE = 0.25;

function expectedEnd(entry: ActiveJob, now: number): number {
  return entry.endsAt > now ? entry.endsAt : now + Math.max(OVERRUN_GRACE_SECONDS, entry.estimateSeconds * OVERRUN_SHARE);
}

function runsAlone(job: MatrixJob, capacity: Capacity): boolean {
  return job.memoryMb > capacity.memoryBudgetMb;
}

function usedMemory(active: readonly ActiveJob[]): number {
  return active.reduce((sum, entry) => sum + entry.memoryMb, 0);
}

function headStartsAt(head: MatrixJob, active: readonly ActiveJob[], now: number, capacity: Capacity): number {
  let usedMb = usedMemory(active);
  for (const entry of [...active].sort((left, right) => expectedEnd(left, now) - expectedEnd(right, now))) {
    usedMb -= entry.memoryMb;
    if (usedMb + head.memoryMb <= capacity.memoryBudgetMb || usedMb === 0) return expectedEnd(entry, now);
  }
  return now;
}

function nextJobIndex(pending: readonly MatrixJob[], active: readonly ActiveJob[], now: number, capacity: Capacity): number {
  const head = pending.at(0);
  if (head === undefined) return -1;
  if (active.length === 0) return 0;
  const usedMb = usedMemory(active);
  if (!runsAlone(head, capacity) && usedMb + head.memoryMb <= capacity.memoryBudgetMb) return 0;
  const headStart = headStartsAt(head, active, now, capacity);
  return pending.findIndex((job) => !runsAlone(job, capacity) && usedMb + job.memoryMb <= capacity.memoryBudgetMb && now + job.estimateSeconds <= headStart);
}

function simulatedSeconds(jobs: readonly MatrixJob[], capacity: Capacity): number {
  const pending = longestFirst(jobs);
  let active: ActiveJob[] = [];
  let now = 0;
  while (pending.length > 0 || active.length > 0) {
    while (active.length < capacity.lanes) {
      const index = nextJobIndex(pending, active, now, capacity);
      const [job] = index < 0 ? [] : pending.splice(index, 1);
      if (job === undefined) break;
      active.push({ endsAt: now + job.estimateSeconds, memoryMb: job.memoryMb, estimateSeconds: job.estimateSeconds });
    }
    now = Math.min(...active.map((entry) => entry.endsAt));
    active = active.filter((entry) => entry.endsAt > now);
  }
  return now;
}

interface PoolResult {
  outcomes: JobOutcome[];
  notStarted: MatrixJob[];
}

async function settledRun(job: MatrixJob, lane: number, run: (job: MatrixJob, lane: number) => Promise<JobOutcome>): Promise<JobOutcome> {
  const started = Date.now();
  try {
    return await run(job, lane);
  } catch (error) {
    return { job, lane, seconds: Math.round((Date.now() - started) / 1000), exitCode: 1, timedOut: false, summary: null, log: null, crash: errorMessage(error) };
  }
}

async function runPool(jobs: readonly MatrixJob[], capacity: Capacity, stopping: AbortSignal, run: (job: MatrixJob, lane: number) => Promise<JobOutcome>): Promise<PoolResult> {
  const pending = longestFirst(jobs);
  const freeLanes = Array.from({ length: capacity.lanes }, (_, index) => HARNESS_SLOT + index);
  const active = new Map<number, Promise<void>>();
  const admitted = new Map<number, ActiveJob>();
  const outcomes: JobOutcome[] = [];
  const startedAt = Date.now();
  const elapsed = () => (Date.now() - startedAt) / 1000;
  const start = (job: MatrixJob, lane: number) => {
    admitted.set(lane, { memoryMb: job.memoryMb, endsAt: elapsed() + job.estimateSeconds, estimateSeconds: job.estimateSeconds });
    const finished = async () => {
      try {
        outcomes.push(await settledRun(job, lane, run));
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

async function runJob(job: MatrixJob, lane: number, outDir: string, logger: Logger): Promise<JobOutcome> {
  const log = join(outDir, `${job.id}.log`);
  const args = ["--import", "tsx", "src/cli.ts", "scenario", ...job.scenarios, "--up", job.topology, "--line", job.line, "--fresh", "--down", "--retry-failed", ...job.flags];
  const started = Date.now();
  logger.info(`[lane ${String(lane)}] ${job.id}: starting (about ${String(Math.round(job.estimateSeconds / 60))} min)`);
  const stream = createWriteStream(log);
  let stdout = "";
  let timedOut = false;
  const exitCode = await new Promise<number>((resolve) => {
    const child = spawn(process.execPath, args, {
      cwd: HARNESS_ROOT,
      env: { ...process.env, MODL_TEST_LANE: laneName(lane), MODL_TEST_SLOT: String(lane) },
      detached: true,
      stdio: ["ignore", "pipe", "pipe"],
    });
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
  const outcome: JobOutcome = { job, lane, seconds, exitCode, timedOut, summary, log, crash: null };
  const counts = summary ? `${String(summary.passed)} passed, ${String(summary.failed)} failed, ${String(summary.flaky)} flaky` : `exit ${String(exitCode)}`;
  const stopped = stopReason(outcome);
  logger.info(`[lane ${String(lane)}] ${job.id}: ${counts}${stopped === null ? "" : `, ${stopped}`} in ${String(seconds)} s`);
  return outcome;
}

function learnTimings(timings: ScenarioTimings, outcome: JobOutcome): void {
  const summary = outcome.summary;
  if (summary === null || outcome.timedOut || summary.interrupted !== null) return;
  const place = outcome.job.timingPlace;
  let scenarioSeconds = 0;
  for (const result of summary.results) {
    scenarioSeconds += result.firstAttempt?.seconds ?? 0;
    if (result.seconds === undefined) continue;
    scenarioSeconds += result.seconds;
    if (result.status === "passed") timings.recordScenario(result.scenario, place, result.seconds);
  }
  if (summary.results.some((result) => result.status === "passed" && result.seconds !== undefined)) timings.recordBoot(place, Math.max(0, outcome.seconds - scenarioSeconds));
  timings.save();
}

function link(path: string | undefined): string {
  return path === undefined ? "" : ` ([report](${relative(REPORTS_DIR, path)}))`;
}

function logLink(outcome: JobOutcome): string {
  return outcome.log === null ? "" : `; see [its log](${relative(REPORTS_DIR, outcome.log)})`;
}

function minutes(seconds: number): string {
  return String(Math.round(seconds / 60));
}

function markdown(tier: MatrixTier, capacity: Capacity, outcomes: readonly JobOutcome[], notStarted: readonly MatrixJob[], seconds: number, estimate: number): string {
  const rows = outcomes.map((outcome) => {
    const summary = outcome.summary;
    const stopped = stopReason(outcome);
    const note = stopped === null ? "" : `, ${stopped}`;
    const counts = summary ? `${String(summary.passed)} | ${String(summary.failed)}${note} | ${String(summary.flaky)} | ${String(summary.skipped)}` : `- | ${stopped ?? `crashed (exit ${String(outcome.exitCode)})`} | - | -`;
    return `| ${outcome.job.id} | ${String(outcome.lane)} | ${counts} | ${String(outcome.seconds)} s |`;
  });
  const notStartedRows = notStarted.map((job) => `| ${job.id} | - | - | not started | - | - | - |`);
  const stoppedJobs = outcomes.flatMap((outcome) => {
    const stopped = stopReason(outcome);
    if (outcome.summary === null || stopped === null) return [];
    const detail = outcome.summary.interrupted === null ? "" : `: ${outcome.summary.interrupted}`;
    return [`- **${outcome.job.id}** ${stopped}${detail}${logLink(outcome)}`];
  });
  const failures = outcomes.flatMap((outcome) =>
    (outcome.summary?.results ?? []).filter((result) => result.status === "failed").map((result) => {
      const first = result.firstAttempt ? `; first attempt: ${result.firstAttempt.reason ?? "failed"}${link(result.firstAttempt.report)}` : "";
      return `- **${outcome.job.id} / ${result.scenario}**: ${result.reason ?? "no reason"}${link(result.report)}${first}`;
    }),
  );
  const crashed = outcomes.filter((outcome) => outcome.summary === null).map((outcome) => {
    const stopped = stopReason(outcome);
    return `- **${outcome.job.id}** did not report a summary${stopped === null ? "" : ` (${stopped})`}${logLink(outcome)}`;
  });
  const flaky = outcomes.flatMap((outcome) =>
    (outcome.summary?.results ?? []).filter((result) => result.firstAttempt !== undefined && result.status === "passed").map((result) => `- ${outcome.job.id} / ${result.scenario}: first attempt ${result.firstAttempt?.reason ?? "failed"}${link(result.firstAttempt?.report)}`),
  );
  return [
    `# Scenario matrix (${tier})`,
    "",
    `${String(outcomes.length)} jobs in ${minutes(seconds)} min on ${String(capacity.lanes)} lanes with ${String(capacity.memoryBudgetMb)} MB for containers (planned ${minutes(estimate)} min).`,
    ...(notStarted.length > 0 ? ["", `Interrupted: ${String(notStarted.length)} queued jobs were not started.`] : []),
    "",
    "| Job | Lane | Passed | Failed | Flaky | Skipped | Time |",
    "|---|---|---|---|---|---|---|",
    ...rows,
    ...notStartedRows,
    "",
    ...(failures.length + crashed.length + stoppedJobs.length > 0 ? ["## Failures", "", ...crashed, ...stoppedJobs, ...failures, ""] : []),
    ...(flaky.length > 0 ? ["## Flaky (passed on the second attempt)", "", ...flaky, ""] : []),
  ].join("\n");
}

async function matrixCapacity(requestedLanes: number | null): Promise<Capacity> {
  const resources = await dockerResources();
  const slotsLeft = HARNESS_SLOTS - HARNESS_SLOT;
  const lanes = requestedLanes ?? Math.min(MAX_LANES, Math.max(1, Math.floor(resources.cpus / CPUS_PER_LANE)));
  if (lanes > slotsLeft) throw new Error(`--lanes ${String(lanes)} needs ${String(lanes)} port slots from slot ${String(HARNESS_SLOT)}, but only ${String(slotsLeft)} exist`);
  return { lanes, memoryBudgetMb: resources.memoryMb - DOCKER_RESERVED_MB };
}

export interface MatrixPlan {
  tier: MatrixTier;
  lanes: number;
  memoryBudgetMb: number;
  plannedMinutes: number;
  jobs: { id: string; scenarios: string[]; estimateMinutes: number; memoryMb: number; runsAlone: boolean }[];
}

export async function planMatrix(tier: MatrixTier, requestedLanes: number | null): Promise<MatrixPlan> {
  const capacity = await matrixCapacity(requestedLanes);
  const jobs = longestFirst(matrixJobs(tier, ScenarioTimings.load()));
  return {
    tier,
    lanes: capacity.lanes,
    memoryBudgetMb: capacity.memoryBudgetMb,
    plannedMinutes: Math.round(simulatedSeconds(jobs, capacity) / 60),
    jobs: jobs.map((job) => ({ id: job.id, scenarios: job.scenarios, estimateMinutes: Math.round(job.estimateSeconds / 6) / 10, memoryMb: job.memoryMb, runsAlone: runsAlone(job, capacity) })),
  };
}

export interface MatrixReport {
  ok: boolean;
  summary: string;
  jobs: number;
  failed: number;
  flaky: number;
  notStarted: number;
}

export async function runMatrix(tier: MatrixTier, requestedLanes: number | null, logger: Logger): Promise<MatrixReport> {
  const outDir = join(REPORTS_DIR, "matrix", new Date().toISOString().replace(/[:.]/g, "-"));
  mkdirSync(outDir, { recursive: true });
  const capacity = await matrixCapacity(requestedLanes);
  const timings = ScenarioTimings.load();
  const jobs = matrixJobs(tier, timings);
  const estimate = simulatedSeconds(jobs, capacity);
  logger.info(`${String(jobs.length)} jobs on ${String(capacity.lanes)} lanes with ${String(capacity.memoryBudgetMb)} MB for containers, planned ${minutes(estimate)} min`);
  const started = Date.now();
  const signals = forwardSignals();
  const pool = await runPool(jobs, capacity, signals.stopping, async (job, lane) => {
    const outcome = await runJob(job, lane, outDir, logger);
    try {
      learnTimings(timings, outcome);
    } catch (error) {
      logger.warn(`could not record the timings of ${job.id}: ${errorMessage(error)}`);
    }
    return outcome;
  });
  signals.release();
  const ordered = jobs.map((entry) => pool.outcomes.find((outcome) => outcome.job === entry)).filter((outcome) => outcome !== undefined);
  const notStarted = jobs.filter((entry) => pool.notStarted.includes(entry));
  if (notStarted.length > 0) logger.info(`matrix interrupted: ${String(notStarted.length)} queued jobs were not started`);
  const summaryFile = join(outDir, "summary.md");
  writeText(summaryFile, markdown(tier, capacity, ordered, notStarted, (Date.now() - started) / 1000, estimate));
  writeJson(join(outDir, "summary.json"), {
    capacity,
    plannedSeconds: Math.round(estimate),
    jobs: ordered.map((outcome) => ({ job: outcome.job, lane: outcome.lane, seconds: outcome.seconds, exitCode: outcome.exitCode, timedOut: outcome.timedOut, crash: outcome.crash, summary: outcome.summary })),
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
