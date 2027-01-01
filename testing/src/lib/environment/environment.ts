import { join, posix } from "node:path";
import { consoleFor, type ServerConsole } from "../console/console";
import { artifactPath, jarsUnder } from "../artifacts";
import { cancellable } from "../cancellation";
import { buildLeakIndex, type LeakIndex } from "../console/console-leaks";
import { mayGrowIntoProblem, scanProblems, type ConsoleProblem } from "../console/console-policy";
import {
  ConsolePatterns,
  DataDirectories,
  EMBEDDED_STARTUP_PROGRESS,
  PANEL_STALL_TIMEOUT_MS,
  PLUGIN_DATA_FOLDER_NAME,
  readyPattern,
  SETUP_CODE_FILE_NAME,
  SetupCodeFiles,
  stopCommand,
} from "../contract/contract";
import { compose, containerExit, containerLogs, containerMemoryMb, containerState, execInContainer, killContainer, readContainerFile, startContainer, stopContainer } from "../docker/docker";
import { InstanceClient } from "../panel/instance";
import { lineOf } from "../server/lines";
import type { Logger } from "../log";
import { parseEntries, type ConsoleEntry } from "../console/log-entries";
import { LogStreamError } from "../console/log-source";
import { ContainerLog, LOG_START, type LogMark } from "../console/logs";
import { OwedRestarts } from "./owed-restarts";
import { REPORTS_DIR } from "../paths";
import { EMBEDDED_PANEL_LOGS, keptPanelLog } from "../console/panel-log";
import { requireEmbeddedArchive } from "../product";
import { releaseFixture } from "../release-fixtures";
import { REPORT_RETENTION_MS, removeOlderThan } from "../retention";
import { settings } from "../settings";
import { isMinecraftKind, requireServer, requireState, saveState, type EnvironmentState, type MinecraftKind, type ServerState } from "./state";
import { CONTAINER_DATA_DIR, containerName } from "../topology/compose";
import { helperContainers } from "../topology/cpu-budget";
import { TOPOLOGIES } from "../topology/index";
import { modlFolderOf, pluginLibraryDir } from "../topology/server-files";
import type { BootContext, BootStep, ModlReadiness } from "../topology/types";
import { errorMessage, readTextFile, sleep, writeText } from "../util";

export type LogCursors = Readonly<Record<string, number>>;

export interface ConsoleWindow {
  problems: ConsoleProblem[];
  unfinished: boolean;
}

export interface StopReport {
  server: string;
  wasRunning: boolean;
  graceful: boolean;
  exitCode: number | null;
}

export interface ServerMemory {
  server: string;
  usedMb: number;
}

export interface LifecycleReport {
  server: string;
  stop?: StopReport;
  readySeconds: number;
}

const MEMORY_READING_LIMIT_MS = 10_000;
const RESTART_CODE_TIMEOUT_MS = 30_000;
const PANEL_SPRING_START_MARGIN_MS = 60_000;
const CORE_START_IDLE_MS = PANEL_STALL_TIMEOUT_MS + PANEL_SPRING_START_MARGIN_MS;
const CORE_START_LIMIT_MS = 1_800_000;
const PANEL_POLL_MS = 1000;
const WORLD_RULE_TIMEOUT_MS = 30_000;
const WORLD_RULE_RETRY_MS = 500;
const PANEL_HOST_LOG_TAIL = 20;

const STOP_PHASES: readonly (readonly ServerState["role"][])[] = [
  ["member", "remote-paper", "standalone"],
  ["proxy"],
  ["backend"],
];

function minecraftKind(server: ServerState): MinecraftKind {
  if (!isMinecraftKind(server.kind)) throw new Error(`${server.name} is a ${server.kind} container, not a Minecraft server`);
  return server.kind;
}

export function secondsSince(started: number): number {
  return Math.round((Date.now() - started) / 100) / 10;
}

export class Environment {
  private instanceClient: InstanceClient | null = null;
  private leaks: Promise<LeakIndex> | null = null;
  private connectFailure: Error | null = null;
  private readonly downOnPurpose = new Set<string>();
  private readonly owed: OwedRestarts;
  readonly state: EnvironmentState;
  private readonly logger: Logger;

  constructor(state: EnvironmentState, logger: Logger) {
    this.state = state;
    this.logger = logger;
    this.owed = new OwedRestarts(state.restartOwed, (times) => {
      this.state.restartOwed = times;
      this.save();
    });
  }

  static current(logger: Logger): Environment {
    return new Environment(requireState(), logger);
  }

  server(name: string): ServerState {
    return requireServer(this.state, name);
  }

  async isRunning(name: string): Promise<boolean> {
    return (await containerState(this.server(name).container)).status === "running";
  }

  private async exitedServers(): Promise<{ name: string; exit: string }[]> {
    const servers = await Promise.all(this.serverNames().map(async (name) => ({ name, exit: containerExit(await containerState(this.server(name).container)) })));
    return servers.flatMap(({ name, exit }) => (exit === null ? [] : [{ name, exit }]));
  }

  async acceptStoppedServers(): Promise<void> {
    for (const { name } of await this.exitedServers()) this.downOnPurpose.add(name);
  }

  async diedServers(): Promise<string[]> {
    return (await this.exitedServers()).filter(({ name }) => !this.downOnPurpose.has(name)).map(({ name, exit }) => `${name} ${exit}`);
  }

  async usedMemory(): Promise<ServerMemory[]> {
    const limit = AbortSignal.timeout(MEMORY_READING_LIMIT_MS);
    const servers = await Promise.all(this.serverNames().map(async (name) => {
      try {
        return await cancellable(limit, async () => this.memoryOf(name));
      } catch (error) {
        this.logger.warn(`${name}: its memory use could not be read: ${errorMessage(error)}`);
        return [];
      }
    }));
    return servers.flat();
  }

  private async memoryOf(name: string): Promise<ServerMemory[]> {
    if (!(await this.isRunning(name))) return [];
    const usedMb = await containerMemoryMb(this.server(name).container);
    if (usedMb === null) throw new Error("its container reports no memory figures");
    return [{ server: name, usedMb }];
  }

  serverNames(): string[] {
    return Object.keys(this.state.servers);
  }

  consoleServerNames(): string[] {
    return this.serverNames().filter((name) => this.server(name).hasConsole);
  }

  console(name = this.state.coreServer): ServerConsole {
    return consoleFor(this.state, this.server(name));
  }

  log(name: string): ContainerLog {
    return new ContainerLog(name, this.server(name).container);
  }

  private noticeHostIsBackend(): boolean {
    return this.server(this.state.instance.noticeServer).role === "backend";
  }

  private noticeModlPath(file: string): string {
    return join(modlFolderOf(this.server(this.state.instance.noticeServer).dataDir), file);
  }

  get instance(): InstanceClient {
    this.instanceClient ??= new InstanceClient(
      this.state.instance,
      this.log(this.state.instance.noticeServer),
      {
        readFile: async (path) => this.readServerFile(this.state.instance.noticeServer, path),
        setupCodeFile: () => (this.noticeHostIsBackend() ? SetupCodeFiles.standalone : this.noticeModlPath(SETUP_CODE_FILE_NAME)),
        dataDirectory: () => (this.noticeHostIsBackend() ? DataDirectories.standalone : this.noticeModlPath(PLUGIN_DATA_FOLDER_NAME)),
        restartForNewSetupCode: async () => this.restartForNewSetupCode(),
      },
      (instance) => {
        this.state.instance = instance;
        this.save();
      },
      this.logger,
    );
    return this.instanceClient;
  }

  async storedObjects(folder: string): Promise<string[]> {
    const dataDirectory = this.noticeHostIsBackend() ? DataDirectories.standalone : this.noticeModlPath(PLUGIN_DATA_FOLDER_NAME);
    const root = posix.resolve(CONTAINER_DATA_DIR, dataDirectory, "storage", "modl_instance", folder);
    const listed = await execInContainer(this.server(this.state.instance.noticeServer).container,
      ["sh", "-c", 'if [ -d "$1" ]; then find "$1" -type f; fi', "sh", root]);
    return listed.stdout.split("\n").filter((line) => line !== "").sort();
  }

  save(): void {
    saveState(this.state);
  }

  async connectServers(): Promise<BootStep[]> {
    if (!this.state.connectPending) return [];
    if (this.connectFailure) throw this.connectFailure;
    try {
      const steps = await TOPOLOGIES[this.state.topology].connect(this.bootContext());
      await this.prepareWorlds();
      this.state.connectPending = false;
      this.save();
      return steps;
    } catch (error) {
      this.connectFailure = new Error(`connecting the servers that wait for the API key failed: ${errorMessage(error)}`);
      throw this.connectFailure;
    }
  }

  async restartForNewSetupCode(): Promise<void> {
    const host = this.state.instance.noticeServer;
    const log = this.log(host);
    const since = await log.mark();
    await this.restart(host);
    await log.waitFor(ConsolePatterns.setupCode, { since, timeoutMs: RESTART_CODE_TIMEOUT_MS });
  }

  problemsExpectedUntilConnected(): readonly RegExp[] {
    return this.state.connectPending ? TOPOLOGIES[this.state.topology].expectedBootProblems : [];
  }

  async readServerFile(name: string, path: string): Promise<string | null> {
    const server = this.server(name);
    const containerPath = posix.resolve(CONTAINER_DATA_DIR, path);
    const dataRelative = posix.relative(CONTAINER_DATA_DIR, containerPath);
    const insideData = dataRelative !== "" && dataRelative !== ".." && !dataRelative.startsWith("../");
    const onHostMount = server.dataMount !== "docker-volume" && insideData;
    return onHostMount ? readTextFile(join(server.dataDir, ...dataRelative.split("/"))) : readContainerFile(server.container, containerPath);
  }

  async leakIndex(): Promise<LeakIndex> {
    this.leaks ??= buildLeakIndex(this.state.pluginJar, this.payloadArchive(), [...this.serverDistributionJars(), ...this.pluginRuntimeLibraries()]).catch(
      (error: unknown) => {
        this.leaks = null;
        throw error;
      },
    );
    return this.leaks;
  }

  private payloadArchive(): string {
    return this.state.options.updateFixture ? releaseFixture("base").embedded : requireEmbeddedArchive();
  }

  private serverDistributionJars(): string[] {
    const artifacts = TOPOLOGIES[this.state.topology].artifacts(this.state.options).map(artifactPath);
    return [...artifacts, ...lineOf(this.state.options).paper.patchedJars()];
  }

  private pluginRuntimeLibraries(): string[] {
    return this.consoleServerNames().flatMap((name) => jarsUnder(pluginLibraryDir(this.server(name).dataDir)));
  }

  async markAll(): Promise<Record<string, LogMark>> {
    const marks = await Promise.all(this.serverNames().map(async (name) => [name, await this.log(name).mark()] as const));
    return Object.fromEntries(marks);
  }

  async reconcileLogs(): Promise<void> {
    await Promise.all(this.serverNames().map(async (name) => this.requirePresent(name, (await this.log(name).reconcile()) === "present")));
  }

  async cursorAll(): Promise<LogCursors> {
    return Object.fromEntries(await Promise.all(this.serverNames().map(async (name) => {
      const cursor = await this.log(name).cursor();
      this.requirePresent(name, cursor !== null);
      return [name, cursor ?? 0] as const;
    })));
  }

  consoleBetween(from: LogCursors, to: LogCursors, ignore: readonly RegExp[]): ConsoleWindow {
    const windows = this.serverNames().map((name) => {
      const entries = parseEntries(this.log(name).linesBetween(from[name] ?? 0, to[name] ?? 0));
      const last = entries.at(-1);
      return { problems: scanProblems(name, entries, ignore), unfinished: last !== undefined && mayGrowIntoProblem(last) };
    });
    return { problems: windows.flatMap((window) => window.problems), unfinished: windows.some((window) => window.unfinished) };
  }

  private requirePresent(name: string, present: boolean): void {
    if (!present && !this.state.connectPending) throw new LogStreamError(`the console of ${name} could not be read: its container does not exist`);
  }

  async startMark(name: string): Promise<LogMark> {
    return (await containerState(this.server(name).container)).startedAt ?? LOG_START;
  }

  async entries(name: string, since: LogMark = LOG_START): Promise<ConsoleEntry[]> {
    return parseEntries(await this.log(name).lines(since));
  }

  async problems(since: Record<string, LogMark> = {}, ignore: readonly RegExp[] = []): Promise<ConsoleProblem[]> {
    const perServer = await Promise.all(
      this.serverNames().map(async (name) => {
        const log = this.log(name);
        const present = (await log.cursor()) !== null;
        this.requirePresent(name, present);
        return present ? scanProblems(name, await this.entries(name, since[name] ?? LOG_START), ignore) : [];
      }),
    );
    return perServer.flat();
  }

  async composeUp(services: string[], options: { build?: boolean } = {}): Promise<void> {
    const args = ["up", "-d", "--force-recreate", "--remove-orphans", ...(options.build ? ["--build"] : []), ...services];
    const recreated = Object.values(this.state.servers).filter((server) => services.includes(server.service));
    await Promise.all(recreated.map(async (server) => this.log(server.name).reconcile()));
    await compose(this.state.project, this.state.composeFile, args, { timeoutMs: options.build ? 1_800_000 : 600_000 });
  }

  async waitForMinecraft(name: string, since: LogMark, readiness: ModlReadiness): Promise<number> {
    const started = Date.now();
    const server = this.server(name);
    const log = this.log(name);
    const ready = readyPattern(minecraftKind(server));
    const failOn = readiness === "none" ? undefined : ConsolePatterns.pluginFailed;
    await log.waitFor(ready, { since, timeoutMs: settings().bootTimeoutMs, requireRunning: true, failOn });
    if (readiness === "core") await this.waitForCore(name, since);
    if (readiness === "member") {
      await log.waitFor(ConsolePatterns.memberNetworkConnected, {
        since,
        timeoutMs: 120_000,
        requireRunning: true,
        failOn: ConsolePatterns.memberKeyRejected,
      });
    }
    if (server.rconPort !== null) await this.console(name).waitForRcon(30_000);
    return secondsSince(started);
  }

  private async waitForCore(name: string, since: LogMark): Promise<void> {
    await this.log(name).waitFor(ConsolePatterns.pluginBooted, {
      since,
      timeoutMs: CORE_START_LIMIT_MS,
      progress: { pattern: EMBEDDED_STARTUP_PROGRESS, idleMs: CORE_START_IDLE_MS },
      requireRunning: true,
      failOn: ConsolePatterns.pluginFailed,
    });
  }

  async waitForReload(name: string, since: LogMark): Promise<number> {
    const started = Date.now();
    await this.waitForCore(name, since);
    await this.waitForPanel();
    return secondsSince(started);
  }

  async waitForPanel(): Promise<number> {
    const started = Date.now();
    const deadline = started + settings().bootTimeoutMs;
    const host = requireServer(this.state, this.state.dataServer);
    while (Date.now() < deadline) {
      if (await this.instance.isHealthy()) return secondsSince(started);
      const state = await containerState(host.container);
      const exit = containerExit(state);
      if (exit !== null) {
        const tail = (await containerLogs(host.container).catch(errorMessage)).trimEnd().split("\n").slice(-PANEL_HOST_LOG_TAIL).join("\n");
        throw new Error(`${host.name} ${exit} before the panel became healthy:\n${tail}`);
      }
      await sleep(PANEL_POLL_MS);
    }
    throw new Error(`the panel at ${this.instance.baseUrl} did not report healthy within ${String(settings().bootTimeoutMs)}ms`);
  }

  async waitReady(name: string, since: LogMark): Promise<number> {
    const started = Date.now();
    const server = this.server(name);
    switch (server.role) {
      case "standalone":
      case "proxy":
        await this.waitForMinecraft(name, since, "core");
        await this.waitForPanel();
        break;
      case "remote-paper":
        await this.waitForMinecraft(name, since, "core");
        break;
      case "member":
        await this.waitForMinecraft(name, since, "member");
        break;
      case "backend":
        await this.waitForPanel();
        break;
    }
    return secondsSince(started);
  }

  private async awaitStatus(server: ServerState, accept: (status: string) => boolean, timeoutMs: number): Promise<boolean> {
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      if (accept((await containerState(server.container)).status)) return true;
      await sleep(500);
    }
    return false;
  }

  async stopGracefully(name: string): Promise<StopReport> {
    const server = this.server(name);
    const before = await containerState(server.container);
    if (before.status !== "running") {
      this.owed.stopped(name);
      return { server: name, wasRunning: false, graceful: true, exitCode: before.exitCode };
    }
    this.downOnPurpose.add(name);
    if (server.hasConsole) {
      await this.console(name)
        .send(stopCommand(minecraftKind(server)))
        .catch((error: unknown) => this.logger.warn(`${name}: stop command failed: ${errorMessage(error)}`));
      if (await this.awaitStatus(server, (status) => status !== "running", 90_000)) {
        this.owed.stopped(name);
        const after = await containerState(server.container);
        return { server: name, wasRunning: true, graceful: after.exitCode === 0, exitCode: after.exitCode };
      }
      this.logger.warn(`${name} did not stop within 90s after the stop command; sending SIGTERM`);
    }
    await stopContainer(server.container, 30);
    const after = await containerState(server.container);
    if (after.status !== "running") this.owed.stopped(name);
    const graceful = !server.hasConsole && (after.exitCode === 0 || after.exitCode === 143);
    return { server: name, wasRunning: true, graceful, exitCode: after.exitCode };
  }

  async startExisting(name: string): Promise<void> {
    this.downOnPurpose.delete(name);
    await startContainer(this.server(name).container);
  }

  owedRestarts(): string[] {
    return this.owed.servers();
  }

  restartOwedSince(name: string): string | null {
    return this.owed.since(name);
  }

  oweRestart(name: string): void {
    this.downOnPurpose.add(name);
    this.owed.owe(name);
  }

  async settleOwedRestarts(names: readonly string[]): Promise<LifecycleReport[]> {
    const reports: LifecycleReport[] = [];
    for (const name of names) {
      try {
        reports.push(await this.restart(name));
      } catch (error) {
        this.owed.owe(name);
        throw new Error(`${name} did not restart: ${errorMessage(error)}`, { cause: error });
      }
    }
    return reports;
  }

  async restart(name: string): Promise<LifecycleReport> {
    const stop = await this.stopGracefully(name);
    const since = await this.log(name).mark();
    await this.startExisting(name);
    return { server: name, stop, readySeconds: await this.waitReady(name, since) };
  }

  async kill(name: string): Promise<{ server: string; exitCode: number | null }> {
    const server = this.server(name);
    this.downOnPurpose.add(name);
    await killContainer(server.container);
    if (await this.awaitStatus(server, (status) => status !== "running", 30_000)) this.owed.stopped(name);
    return { server: name, exitCode: (await containerState(server.container)).exitCode };
  }

  async start(name: string): Promise<LifecycleReport> {
    const since = await this.log(name).mark();
    await this.startExisting(name);
    return { server: name, readySeconds: await this.waitReady(name, since) };
  }

  async stopAll(): Promise<StopReport[]> {
    const reports: StopReport[] = [];
    for (const phase of STOP_PHASES) {
      const names = this.serverNames().filter((name) => phase.includes(this.server(name).role));
      reports.push(...(await Promise.all(names.map(async (name) => this.stopGracefully(name)))));
    }
    return reports;
  }

  async panelLog(): Promise<string | null> {
    const written = this.noticeHostIsBackend() ? await this.consoleText(this.state.instance.noticeServer) : await this.embeddedPanelLog();
    return written === "" ? null : keptPanelLog(written, this.secrets());
  }

  private async consoleText(name: string): Promise<string> {
    return (await this.log(name).lines()).map((line) => `${line.ts} ${line.text}\n`).join("");
  }

  private async embeddedPanelLog(): Promise<string> {
    const files = await Promise.all(EMBEDDED_PANEL_LOGS.map(async (file) => this.readServerFile(this.state.instance.noticeServer, this.noticeModlPath(file))));
    return files.map((content) => content ?? "").join("");
  }

  private secrets(): string[] {
    const { apiKey, sessionKey, cookies } = this.state.instance;
    return [this.state.rconPassword, this.state.forwardingSecret, apiKey ?? "", sessionKey ?? "", ...Object.values(cookies)];
  }

  async archiveLogs(): Promise<string> {
    const archive = join(REPORTS_DIR, "logs");
    removeOlderThan(archive, REPORT_RETENTION_MS);
    const directory = join(archive, `${this.state.topology}-${new Date().toISOString().replace(/[:.]/g, "-")}`);
    for (const name of this.serverNames()) {
      writeText(join(directory, `${name}.log`), await this.archivedConsole(name, async () => this.consoleText(name)));
    }
    for (const { name } of helperContainers(this.state.options)) {
      const container = containerName(this.state.topology, name);
      writeText(join(directory, `${name}.log`), await this.archivedConsole(name, async () => containerLogs(container)));
    }
    return directory;
  }

  private async archivedConsole(name: string, read: () => Promise<string>): Promise<string> {
    try {
      return await read();
    } catch (error) {
      this.logger.warn(`${name}: its console could not be archived: ${errorMessage(error)}`);
      return `${errorMessage(error)}\n`;
    }
  }

  async prepareWorlds(): Promise<void> {
    for (const name of this.serverNames().filter((server) => this.server(server).rconPort !== null)) {
      for (const command of lineOf(this.state.options).paper.worldRules()) {
        await this.sendWorldRule(name, command);
      }
    }
  }

  private async sendWorldRule(name: string, command: string): Promise<void> {
    const deadline = Date.now() + WORLD_RULE_TIMEOUT_MS;
    for (;;) {
      try {
        await this.console(name).rcon(command);
        return;
      } catch (error) {
        if (Date.now() >= deadline) throw new Error(`${name} did not accept "${command}" over RCON: ${errorMessage(error)}`, { cause: error });
        this.logger.debug(`${name}: ${command} failed (${errorMessage(error)}), retrying`);
        await sleep(WORLD_RULE_RETRY_MS);
      }
    }
  }

  bootContext(): BootContext {
    return {
      state: this.state,
      logger: this.logger,
      instance: this.instance,
      console: (name) => this.console(name),
      log: (name) => this.log(name),
      mark: async (name) => this.log(name).mark(),
      composeUp: async (services, options) => this.composeUp(services, options),
      stopGracefully: async (name) => {
        await this.stopGracefully(name);
      },
      startExisting: async (name) => this.startExisting(name),
      waitForMinecraft: async (name, since, readiness) => this.waitForMinecraft(name, since, readiness),
      waitForPanel: async () => this.waitForPanel(),
      save: () => this.save(),
    };
  }
}
