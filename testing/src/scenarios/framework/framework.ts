import { join } from "node:path";
import { JoinRefusedError, type TestBot } from "../../lib/bot/bot";
import { cancellable, cancellationError } from "../../lib/cancellation";
import { BotPool, entryTarget } from "../../lib/bot/pool";
import type { ConsoleResult, ConsoleRunOptions } from "../../lib/console/console";
import type { ConsoleProblem } from "../../lib/console/console-policy";
import { ConsoleCommands, PaperProblems, type SetupPhase } from "../../lib/contract/contract";
import type { Environment, LifecycleReport } from "../../lib/environment/environment";
import type { InstanceClient } from "../../lib/panel/instance";
import type { Logger } from "../../lib/log";
import type { LogMark } from "../../lib/console/logs";
import { REPORTS_DIR } from "../../lib/paths";
import { settings } from "../../lib/settings";
import type { LineName, TopologyName, UpOptions, VoicePlugin } from "../../lib/environment/state";
import type { VoiceClient } from "../../lib/voice/client";
import { voiceClientFor } from "../../lib/voice/hosts";
import { errorDetail, errorMessage, sleep, type Awaitable, truncate, uniquePlayerName, writeJson, writeText } from "../../lib/util";
import { ConsoleScan } from "./console-scan";
import { JoinRaceLedger, type JoinRaceSource, type KnownJoinRace, type KnownOccurrence } from "./join-race";

export interface Coverage {
  lines: "every" | "reference";
  topologies: "every" | "one-per-core-platform" | "one-per-voice-host" | "one-per-backend" | "one";
}

export const COVERAGE = {
  everywhere: { lines: "every", topologies: "every" },
  referenceLine: { lines: "reference", topologies: "every" },
  oneTopology: { lines: "every", topologies: "one" },
  onePerCorePlatform: { lines: "every", topologies: "one-per-core-platform" },
  perVoiceHost: { lines: "every", topologies: "one-per-voice-host" },
  referenceLinePerBackend: { lines: "reference", topologies: "one-per-backend" },
  once: { lines: "reference", topologies: "one" },
} as const satisfies Record<string, Coverage>;

export type Isolation = "alone" | "load";

export interface Scenario {
  name: string;
  description: string;
  topologies: readonly TopologyName[];
  lines?: readonly LineName[];
  coverage: Coverage;
  voice?: readonly VoicePlugin[];
  setupPhase?: SetupPhase;
  exclusive?: Isolation;
  outsideTiers?: string;
  restartsCoreFirst?: true;
  requires?: () => void;
  unsupportedBy?(options: UpOptions): string | null;
  run(t: ScenarioContext): Promise<void>;
}

export function defineScenario(scenario: Scenario): Scenario {
  return scenario;
}

export function notApplicableReason(scenario: Scenario, options: UpOptions): string | null {
  if (!scenario.topologies.includes(options.topology)) return `runs on ${scenario.topologies.join(", ")}`;
  if (scenario.lines && !scenario.lines.includes(options.line)) return `not applicable on the ${options.line} line (runs on ${scenario.lines.join(", ")})`;
  if (scenario.voice && !scenario.voice.some((plugin) => plugin === options.voice)) return `needs a voice plugin (up with --voice ${scenario.voice.join(" or --voice ")})`;
  return scenario.unsupportedBy?.(options) ?? null;
}

export function restartsDue(scenario: Scenario, owed: readonly string[], coreServer: string): string[] {
  return scenario.restartsCoreFirst === true ? owed.filter((server) => server !== coreServer) : [...owed];
}

export function unkeptRestart(scenario: Scenario, coreServer: string, owedBefore: string | null, owedAfter: string | null): string | null {
  if (scenario.restartsCoreFirst !== true || owedBefore === null || owedAfter !== owedBefore) return null;
  return `${scenario.name} says it restarts ${coreServer} first, but it never stopped it`;
}

async function setupPhaseMismatch(scenario: Scenario, env: Environment): Promise<string | null> {
  if (!scenario.setupPhase) return null;
  const status = await env.instance.setupStatus().catch(() => null);
  if (status === null || status.phase === scenario.setupPhase) return null;
  const presetOwner = env.state.options.presetAdminEmail === null ? "" : ` --admin-email ${env.state.options.presetAdminEmail}`;
  const fresh = `up ${env.state.topology} --fresh --defer-setup${presetOwner}`;
  return `needs a fresh instance in ${scenario.setupPhase}, but it is in ${status.phase} (start one with ${fresh} and run this scenario first)`;
}

export interface StepOptions {
  timeoutMs?: number;
  allowConsoleErrors?: boolean;
  ignoreProblems?: readonly RegExp[];
}

export interface CheckRecord {
  name: string;
  ok: boolean;
  evidence?: unknown;
}

export interface EvidenceRecord {
  label: string;
  data: unknown;
}

export interface StepRecord {
  name: string;
  ok: boolean;
  ms: number;
  error?: string;
  inconclusive?: string;
  diedServers?: string[];
  checks: CheckRecord[];
  evidence: EvidenceRecord[];
  consoleProblems?: ConsoleProblem[];
  knownProblems?: ConsoleProblem[];
  pairedRefusal?: ConsoleProblem;
}

type LogMarks = Record<string, LogMark>;

interface StepTolerance {
  allowErrors: boolean;
  expected: readonly RegExp[];
}

interface JudgedProblems {
  problems: ConsoleProblem[];
  known: ConsoleProblem[];
}

const RACE_EVIDENCE_POLLS = 5;
const RACE_EVIDENCE_POLL_MS = 400;
const REJOIN_BACKOFF_MS = 1000;
const OUTSIDE_STEPS = "outside the steps";

export interface ScenarioReport {
  scenario: string;
  description: string;
  topology: TopologyName;
  line: LineName;
  startedAt: string;
  finishedAt?: string;
  status: "passed" | "failed" | "skipped" | "inconclusive";
  reason?: string;
  steps: StepRecord[];
  notes: string[];
  knownOccurrences?: KnownOccurrence[];
  file?: string;
  panelLog?: string;
}

export class StepFailure extends Error {}

class FailedStep extends StepFailure {}

export class InconclusiveStep extends Error {}

export type StepVerdict<T> = { kind: "passed"; value: T } | { kind: "failed"; error: string } | { kind: "inconclusive"; reason: string };

export function stepVerdict<T>(record: StepRecord, outcome: { value: T } | null): StepVerdict<T> {
  const failedChecks = record.checks.filter((check) => !check.ok).map((check) => check.name);
  const failures = [
    ...(failedChecks.length > 0 ? [`failed checks: ${failedChecks.join("; ")}`] : []),
    ...(record.error === undefined ? [] : [record.error]),
    ...(record.diedServers ?? []),
  ];
  if (outcome !== null && record.ok && failures.length === 0) {
    return record.inconclusive === undefined ? { kind: "passed", value: outcome.value } : { kind: "inconclusive", reason: record.inconclusive };
  }
  const failure = failures.length > 0 ? failures.join("; ") : "the step failed";
  return { kind: "failed", error: record.inconclusive === undefined ? failure : `${failure}; inconclusive: ${record.inconclusive}` };
}

const DEFAULT_STEP_TIMEOUT_MS = 120_000;
const VOICE_CONNECT_TIMEOUT_MS = 30_000;
const SERVER_START_MARGIN_MS = 240_000;

async function withTimeout<T>(body: () => Awaitable<T>, ms: number): Promise<T> {
  const step = new AbortController();
  const timer = setTimeout(() => step.abort(new StepFailure(`step timed out after ${ms}ms`)), ms);
  const expiry = new Promise<never>((_, reject) => {
    step.signal.addEventListener("abort", () => reject(cancellationError(step.signal)), { once: true });
  });
  try {
    return await Promise.race([cancellable(step.signal, body), expiry]);
  } finally {
    clearTimeout(timer);
    step.abort(new StepFailure("step finished"));
  }
}

export class ScenarioContext {
  private readonly pool: BotPool;
  private readonly strays = new Set<TestBot>();
  private readonly voices = new Set<VoiceClient>();
  private readonly reloaded = new Set<string>();
  private current: StepRecord | null = null;
  private problemsExpectedInStep: RegExp[] = [];
  private tolerance: StepTolerance = { allowErrors: false, expected: [] };
  private lateFailure: FailedStep | null = null;
  private readonly scan: ConsoleScan;
  readonly env: Environment;
  readonly logger: Logger;
  private readonly report: ScenarioReport;
  private readonly joinRace: JoinRaceLedger | null;

  constructor(env: Environment, logger: Logger, report: ScenarioReport, joinRace: KnownJoinRace | null) {
    this.env = env;
    this.logger = logger;
    this.report = report;
    this.scan = new ConsoleScan(env);
    this.joinRace = joinRace === null ? null : new JoinRaceLedger(joinRace);
    this.pool = new BotPool(() => entryTarget(env.state), logger);
  }

  get topology(): TopologyName {
    return this.env.state.topology;
  }

  get instance(): InstanceClient {
    return this.env.instance;
  }

  get coreServer(): string {
    return this.env.state.coreServer;
  }

  get noticeServer(): string {
    return this.env.state.instance.noticeServer;
  }

  playerName(prefix: string): string {
    return uniquePlayerName(prefix);
  }

  async sleep(ms: number): Promise<void> {
    return sleep(ms);
  }

  async step<T>(name: string, body: () => Awaitable<T>, options: StepOptions = {}): Promise<T> {
    const record: StepRecord = { name, ok: true, ms: 0, checks: [], evidence: [] };
    this.current = record;
    const started = Date.now();
    const allowErrors = options.allowConsoleErrors === true;
    const tolerated = options.ignoreProblems ?? [];
    if (allowErrors || tolerated.length > 0) await this.chargeLateProblems();
    this.problemsExpectedInStep = [...tolerated, ...this.env.problemsExpectedUntilConnected()];
    await this.scan.start();
    this.logger.info(`> ${name}`);
    let outcome: { value: T } | null = null;
    try {
      outcome = { value: await withTimeout(body, options.timeoutMs ?? DEFAULT_STEP_TIMEOUT_MS) };
    } catch (error) {
      record.ok = false;
      record.error = errorMessage(error);
    }
    this.tolerance = { allowErrors, expected: this.problemsExpectedInStep };
    const tolerant = allowErrors || this.problemsExpectedInStep.length > 0;
    const joinedInRace = this.joinRace !== null && this.joinRace.firstJoinMarks !== null;
    const passedSoFar = record.ok && record.inconclusive === undefined && record.checks.every((check) => check.ok);
    const { problems, known } = await this.stepProblems(record, tolerant || joinedInRace || !passedSoFar);
    if (known.length > 0) record.knownProblems = known;
    const firstProblem = problems[0];
    if (firstProblem) {
      record.consoleProblems = problems;
      if (!allowErrors) {
        record.ok = false;
        record.error ??= `${problems.length} console problem(s), first on ${firstProblem.server}: ${truncate(firstProblem.message, 200)}`;
      }
    }
    if (!record.ok || !passedSoFar) await this.recordDiedServers(record);
    const verdict = stepVerdict(record, outcome);
    if (verdict.kind === "failed") {
      record.ok = false;
      record.error = verdict.error;
    }
    record.ms = Date.now() - started;
    this.report.steps.push(record);
    this.current = null;
    this.problemsExpectedInStep = [];
    switch (verdict.kind) {
      case "failed":
        this.logger.info(`FAIL ${name} (${record.ms}ms): ${verdict.error}`);
        throw new FailedStep(`step "${name}" failed: ${verdict.error}`);
      case "inconclusive":
        this.logger.warn(`INCONCLUSIVE ${name} (${record.ms}ms): ${verdict.reason}`);
        throw new InconclusiveStep(`step "${name}" was inconclusive: ${verdict.reason}`);
      case "passed":
        this.logger.info(`PASS ${name} (${record.ms}ms)`);
        return verdict.value;
    }
  }

  private async recordDiedServers(record: StepRecord): Promise<void> {
    try {
      const died = await this.env.diedServers();
      if (died.length > 0) record.diedServers = died;
    } catch (error) {
      this.note(`whether a server died could not be read: ${errorMessage(error)}`);
    }
  }

  private async stepProblems(record: StepRecord, settle: boolean): Promise<JudgedProblems> {
    try {
      return await this.judgedProblems(settle, this.problemsExpectedInStep);
    } catch (error) {
      record.ok = false;
      record.error = [record.error, errorMessage(error)].filter((part) => part !== undefined).join("; ");
      return { problems: [], known: [] };
    }
  }

  private async judgedProblems(settle: boolean, expected: readonly RegExp[]): Promise<JudgedProblems> {
    const scanned = settle ? await this.scan.settledSinceLastScan(expected) : await this.scan.sinceLastScan(expected);
    const known = await this.knownProblems(scanned, expected);
    return { problems: scanned.filter((problem) => !known.includes(problem)), known };
  }

  private async chargeLateProblems(): Promise<void> {
    const last = this.report.steps.at(-1);
    if (last === undefined) return;
    const failure = await this.lateProblemsOf(last).catch(errorMessage);
    if (failure === null) return;
    last.ok = false;
    last.error = [last.error, failure].filter((part) => part !== undefined).join("; ");
    this.lateFailure ??= new FailedStep(`step "${last.name}" failed: ${last.error}`);
  }

  private async lateProblemsOf(last: StepRecord): Promise<string | null> {
    const { problems } = await this.judgedProblems(true, this.tolerance.expected);
    const first = problems[0];
    if (first === undefined) return null;
    last.consoleProblems = [...(last.consoleProblems ?? []), ...problems];
    if (this.tolerance.allowErrors) return null;
    return `${String(problems.length)} console problem(s) right after the step, first on ${first.server}: ${truncate(first.message, 200)}`;
  }

  async finish(): Promise<void> {
    await this.chargeLateProblems();
    if (this.lateFailure !== null) throw this.lateFailure;
  }

  failureOf(error: unknown): unknown {
    if (!(error instanceof FailedStep) && !(error instanceof InconclusiveStep)) {
      this.report.steps.push({ name: OUTSIDE_STEPS, ok: false, ms: 0, error: errorMessage(error), checks: [], evidence: [] });
    }
    return this.lateFailure ?? error;
  }

  private async knownProblems(scanned: readonly ConsoleProblem[], expected: readonly RegExp[]): Promise<ConsoleProblem[]> {
    const ledger = this.joinRace;
    if (ledger === null) return [];
    const marks = ledger.firstJoinMarks;
    const sinceFirstJoin = marks === null ? [] : await this.env.problems(marks, expected);
    return ledger.tolerated(scanned, sinceFirstJoin);
  }

  private async refusalEvidence(ledger: JoinRaceLedger, refusal: JoinRefusedError, marks: LogMarks): Promise<ConsoleProblem | undefined> {
    if (!ledger.race.symptom.test(refusal.reason)) return undefined;
    for (let poll = 0; poll < RACE_EVIDENCE_POLLS; poll += 1) {
      const evidence = ledger.refusal(refusal.username, refusal.reason, await this.env.problems(marks));
      if (evidence !== undefined) return evidence;
      await sleep(RACE_EVIDENCE_POLL_MS);
    }
    return undefined;
  }

  async sendReload(server: string): Promise<void> {
    if (this.current === null) throw new StepFailure("sendReload runs only inside a step, which owns the reload's expected problems");
    this.problemsExpectedInStep.push(PaperProblems.reloadCommandTreeRace);
    this.reloaded.add(server);
    await this.env.console(server).send(ConsoleCommands.reload);
  }

  check(name: string, condition: boolean, evidence?: unknown): boolean {
    const record: CheckRecord = { name, ok: condition, ...(evidence === undefined ? {} : { evidence }) };
    if (this.current) this.current.checks.push(record);
    else this.report.notes.push(`${condition ? "ok" : "FAILED"}: ${name}`);
    if (!condition) this.logger.warn(`check failed: ${name} ${truncate(JSON.stringify(evidence ?? null), 400)}`);
    if (!condition && this.current === null) throw new StepFailure(`check failed outside a step: ${name}`);
    return condition;
  }

  expectMatch(name: string, actual: string | readonly string[], pattern: RegExp): boolean {
    const text = typeof actual === "string" ? actual : actual.join("\n");
    return this.check(name, pattern.test(text), { expected: String(pattern), actual: truncate(text, 1500) });
  }

  require(condition: unknown, message: string): asserts condition {
    const holds = Boolean(condition);
    if (!holds) throw new StepFailure(message);
  }

  fail(message: string): never {
    throw new StepFailure(message);
  }

  inconclusive(reason: string): void {
    if (this.current === null) throw new StepFailure(`an inconclusive verdict needs a step: ${reason}`);
    this.current.inconclusive = reason;
  }

  evidence(label: string, data: unknown): void {
    if (this.current) this.current.evidence.push({ label, data });
    else this.report.notes.push(`${label}: ${truncate(JSON.stringify(data), 600)}`);
  }

  note(message: string): void {
    this.report.notes.push(message);
    this.logger.info(`note: ${message}`);
  }

  async bot(username: string): Promise<TestBot> {
    const ledger = this.joinRace;
    if (ledger === null) return this.pool.join(username);
    for (let attempt = 1; ; attempt += 1) {
      const marks = await this.env.markAll();
      let joined: TestBot;
      try {
        joined = await this.pool.join(username);
      } catch (error) {
        if (!(error instanceof JoinRefusedError)) throw error;
        const evidence = await this.refusalEvidence(ledger, error, marks);
        if (evidence === undefined) throw error;
        if (attempt > ledger.race.retries) {
          if (this.current !== null) this.current.pairedRefusal = evidence;
          throw error;
        }
        this.logger.warn(`bot ${username} was refused by known breakage ${ledger.race.id} (${ledger.race.upstream}); join attempt ${String(attempt + 1)}`);
        await sleep(REJOIN_BACKOFF_MS);
        continue;
      }
      if (this.current !== null) ledger.joined(username, marks);
      return joined;
    }
  }

  newBot(username: string): TestBot {
    const bot = this.pool.create(username);
    this.strays.add(bot);
    return bot;
  }

  quitBot(username: string): void {
    this.pool.quit(username);
  }

  async voice(bot: TestBot, timeoutMs = VOICE_CONNECT_TIMEOUT_MS): Promise<VoiceClient> {
    const client = voiceClientFor(this.env.state.options, bot.pluginChannels(), this.logger);
    this.voices.add(client);
    await client.connect(timeoutMs);
    return client;
  }

  quitAllBots(): void {
    for (const voice of this.voices) voice.close();
    this.voices.clear();
    this.pool.quitAll();
    for (const bot of this.strays) bot.quit();
    this.strays.clear();
  }

  async connectPendingServers(name: string): Promise<void> {
    if (!this.env.state.connectPending) return;
    await this.step(name, async () => this.env.connectServers(), { timeoutMs: settings().bootTimeoutMs + SERVER_START_MARGIN_MS });
  }

  async settleOwedRestarts(servers: readonly string[]): Promise<void> {
    if (servers.length === 0) return;
    await this.step(
      "the servers whose settings were put back are restarted",
      async () => this.evidence("restarts", await this.env.settleOwedRestarts(servers)),
      { timeoutMs: servers.length * (settings().bootTimeoutMs + SERVER_START_MARGIN_MS) },
    );
  }

  oweRestart(server: string): void {
    this.quitAllBots();
    this.env.oweRestart(server);
    this.evidence("restart owed", server);
  }

  async consoleRun(command: string, options: ConsoleRunOptions & { server?: string } = {}): Promise<ConsoleResult> {
    const result = await this.env.console(options.server ?? this.coreServer).run(command, options);
    this.evidence(`console ${result.server}: ${command}`, { matched: result.matched, lines: result.lines.slice(-12) });
    return result;
  }

  async consoleExpect(command: string, expect: RegExp, options: { server?: string; timeoutMs?: number } = {}): Promise<ConsoleResult> {
    const result = await this.consoleRun(command, { ...options, expect, timeoutMs: options.timeoutMs ?? 30_000 });
    this.require(result.matched !== null, `console '${command}' never printed ${expect.toString()}`);
    return result;
  }

  async restart(server: string): Promise<LifecycleReport> {
    this.quitAllBots();
    return this.env.restart(server);
  }

  async restartReloadedServers(): Promise<void> {
    for (const server of this.reloaded) {
      this.logger.info(`restarting ${server}, which this scenario reloaded, so the next one starts on a clean server`);
      await this.env.restart(server);
    }
  }

  async kill(server: string): Promise<{ server: string; exitCode: number | null }> {
    this.quitAllBots();
    return this.env.kill(server);
  }

  async start(server: string): Promise<LifecycleReport> {
    return this.env.start(server);
  }
}

export interface RunResult {
  report: ScenarioReport;
  ok: boolean;
}

function reportFile(report: ScenarioReport, extension: "json" | "server.log"): string {
  const stamp = report.startedAt.replace(/[:.]/g, "-");
  return join(REPORTS_DIR, "scenarios", report.topology, `${report.scenario}--${report.line}--${stamp}.${extension}`);
}

async function keepPanelLog(env: Environment, report: ScenarioReport): Promise<void> {
  try {
    const log = await env.panelLog();
    if (log === null) {
      report.notes.push("the panel wrote no log");
      return;
    }
    const file = reportFile(report, "server.log");
    writeText(file, log);
    report.panelLog = file;
  } catch (error) {
    report.notes.push(`the panel log could not be kept: ${errorMessage(error)}`);
  }
}

export async function runScenario(scenario: Scenario, env: Environment, logger: Logger, joinRaceSource: JoinRaceSource): Promise<RunResult> {
  const report: ScenarioReport = {
    scenario: scenario.name,
    description: scenario.description,
    topology: env.state.topology,
    line: env.state.options.line,
    startedAt: new Date().toISOString(),
    status: "passed",
    steps: [],
    notes: [],
  };
  const skipReason = notApplicableReason(scenario, env.state.options) ?? (await setupPhaseMismatch(scenario, env));
  if (skipReason !== null) {
    report.status = "skipped";
    report.reason = skipReason;
    return { report, ok: true };
  }
  logger.info(`=== ${scenario.name} (${env.state.topology}, ${env.state.options.line} line): ${scenario.description}`);
  const joinRace = joinRaceSource((occurrence) => {
    report.knownOccurrences = [...(report.knownOccurrences ?? []), occurrence];
  });
  const context = new ScenarioContext(env, logger, report, joinRace);
  const { coreServer } = env.state;
  try {
    if (!scenario.setupPhase) await context.connectPendingServers("the servers waiting for the API key are connected");
    await context.settleOwedRestarts(restartsDue(scenario, env.owedRestarts(), coreServer));
    const owedBefore = env.restartOwedSince(coreServer);
    await scenario.run(context);
    context.quitAllBots();
    await context.finish();
    const unkept = unkeptRestart(scenario, coreServer, owedBefore, env.restartOwedSince(coreServer));
    if (unkept !== null) throw new StepFailure(unkept);
  } catch (thrown) {
    const error = context.failureOf(thrown);
    report.status = error instanceof InconclusiveStep ? "inconclusive" : "failed";
    report.reason = errorMessage(error);
    if (!(error instanceof StepFailure) && !(error instanceof InconclusiveStep)) report.notes.push(`aborted: ${errorDetail(error)}`);
  } finally {
    context.quitAllBots();
  }
  if (report.steps.length === 0 && report.status === "passed") {
    report.status = "failed";
    report.reason = "scenario ran no steps";
  }
  report.finishedAt = new Date().toISOString();
  if (report.status === "failed") await keepPanelLog(env, report);
  if (report.status !== "passed") {
    await context.restartReloadedServers().catch((error: unknown) => {
      report.notes.push(`a reloaded server did not restart: ${errorMessage(error)}`);
    });
  }
  report.file = reportFile(report, "json");
  writeJson(report.file, report);
  logger.info(`=== ${report.status.toUpperCase()} ${scenario.name}${report.reason ? `: ${report.reason}` : ""}`);
  return { report, ok: report.status !== "failed" };
}
