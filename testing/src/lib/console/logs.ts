import { z } from "zod";
import { containerState } from "../docker/docker";
import { timestampKey, type LogLine } from "./log-lines";
import { LogStreamError } from "./log-source";
import { logStreamOf, type ContainerLogStream, type ContainerPresence } from "./log-stream";
import { MARKS_FILE } from "../paths";
import { readJson, writeJson, type Awaitable } from "../util";

export { parseOutput, timestampKey, type LogLine } from "./log-lines";

export type LogMark = string;

export const LOG_START: LogMark = "";

export interface ProgressWindow {
  pattern: RegExp;
  idleMs: number;
}

export interface WaitOptions {
  since?: LogMark;
  timeoutMs: number;
  failOn?: RegExp | undefined;
  requireRunning?: boolean;
  progress?: ProgressWindow;
}

class ProgressTracker {
  private readonly window: ProgressWindow;
  private lastProgressAt = Date.now();
  private suspected = false;

  constructor(window: ProgressWindow) {
    this.window = window;
  }

  async stall(fresh: readonly LogLine[], readInFull: () => Promise<unknown>): Promise<string | null> {
    if (fresh.some((line) => this.window.pattern.test(line.text))) this.lastProgressAt = Date.now();
    const idle = Date.now() - this.lastProgressAt;
    if (idle <= this.window.idleMs) {
      this.suspected = false;
      return null;
    }
    if (this.suspected) return `no progress line matching ${this.window.pattern.toString()} for ${idle}ms`;
    this.suspected = true;
    await readInFull();
    return null;
  }
}

const STATE_CHECK_MS = 3000;
const IDLE_RECHECK_MS = 250;
const TAIL_LINES = 40;

export interface StreamAccess {
  streamOf(container: string): ContainerLogStream;
  fullReadMs: number;
}

const DOCKER_STREAMS: StreamAccess = { streamOf: logStreamOf, fullReadMs: 5000 };

export class LogWaitError extends Error {}

function floorOf(since: LogMark): bigint | null {
  return since === LOG_START ? null : timestampKey(since);
}

export class ContainerLog {
  readonly server: string;
  readonly container: string;
  private readonly access: StreamAccess;

  constructor(server: string, container: string, access: StreamAccess = DOCKER_STREAMS) {
    this.server = server;
    this.container = container;
    this.access = access;
  }

  private get stream(): ContainerLogStream {
    return this.access.streamOf(this.container);
  }

  async reconcile(): Promise<ContainerPresence> {
    return this.stream.reconciled();
  }

  async lines(since: LogMark = LOG_START): Promise<LogLine[]> {
    if ((await this.reconcile()) === "not-created") throw new LogStreamError(`the console of ${this.server} could not be read: its container ${this.container} does not exist`);
    return this.stream.since(floorOf(since));
  }

  async cursor(): Promise<number | null> {
    return (await this.stream.attached()) === "present" ? this.stream.cursor : null;
  }

  linesBetween(from: number, to: number): LogLine[] {
    return this.stream.between(from, to);
  }

  async text(since: LogMark = LOG_START): Promise<string[]> {
    return (await this.lines(since)).map((line) => line.text);
  }

  async printedSoFar(since: LogMark): Promise<string[]> {
    await this.stream.attached();
    return this.stream.since(floorOf(since)).map((line) => line.text);
  }

  async mark(): Promise<LogMark> {
    return (await this.stream.lastMark()) ?? LOG_START;
  }

  async find(pattern: RegExp, since: LogMark = LOG_START): Promise<LogLine[]> {
    return (await this.lines(since)).filter((line) => pattern.test(line.text));
  }

  async untilFound(since: LogMark, timeoutMs: number, found: (fresh: readonly LogLine[]) => Awaitable<LogLine | null>): Promise<LogLine | null> {
    const deadline = Date.now() + timeoutMs;
    const floor = floorOf(since);
    const stream = this.stream;
    await stream.reconciled();
    let nextFullRead = Date.now() + this.access.fullReadMs;
    let checkedTo = stream.containerStart;
    while (Date.now() < deadline) {
      if (Date.now() >= nextFullRead) {
        await stream.reconciled();
        nextFullRead = Date.now() + this.access.fullReadMs;
      } else {
        await stream.attached();
      }
      const from = checkedTo;
      checkedTo = stream.cursor;
      const fresh = stream.between(from, checkedTo).filter((line) => floor === null || line.key > floor);
      const hit = await found(fresh);
      if (hit !== null) return hit;
      if (stream.cursor === checkedTo) await stream.nextLine(Math.min(IDLE_RECHECK_MS, Math.max(1, deadline - Date.now())));
    }
    return found(await this.lines(since));
  }

  async waitFor(pattern: RegExp, options: WaitOptions): Promise<LogLine> {
    const since = options.since ?? LOG_START;
    const progress = options.progress ? new ProgressTracker(options.progress) : null;
    let nextStateCheck = Date.now() + STATE_CHECK_MS;
    const hit = await this.untilFound(since, options.timeoutMs, async (fresh) => {
      const match = fresh.find((line) => pattern.test(line.text));
      if (match) return match;
      const failOn = options.failOn;
      const failure = failOn ? fresh.find((line) => failOn.test(line.text)) : undefined;
      if (failure) throw new LogWaitError(`${this.server}: ${failure.text}`);
      const stall = await progress?.stall(fresh, async () => this.reconcile());
      if (stall) throw new LogWaitError(`${this.server}: no console line matching ${pattern.toString()}, and ${stall}`);
      if (options.requireRunning && Date.now() >= nextStateCheck) {
        await this.assertRunning(since);
        nextStateCheck = Date.now() + STATE_CHECK_MS;
      }
      return null;
    });
    if (hit === null) throw new LogWaitError(`${this.server}: no console line matching ${pattern.toString()} within ${options.timeoutMs}ms`);
    return hit;
  }

  private async assertRunning(since: LogMark): Promise<void> {
    const state = await containerState(this.container);
    if (state.status === "running" || state.status === "created" || state.status === "restarting") return;
    const tail = this.stream.since(floorOf(since)).slice(-TAIL_LINES).map((line) => line.text).join("\n");
    const reason = state.oomKilled ? "out of memory (its container limit, or Docker itself ran out)" : `exit code ${String(state.exitCode)}`;
    throw new LogWaitError(`${this.server} stopped (${state.status}, ${reason}). Last console lines:\n${tail}`);
  }
}

const LOG_MARKS = z.record(z.string(), z.string());

export function loadMarks(): Record<string, LogMark> {
  return readJson(MARKS_FILE, LOG_MARKS, {});
}

export function saveMarks(marks: Record<string, LogMark>): void {
  writeJson(MARKS_FILE, marks);
}
