import { EventEmitter } from "node:events";
import { setTimeout as pause } from "node:timers/promises";
import { cancellableDelay } from "../cancellation";
import { chronological, parseLine, type LogLine } from "./log-lines";
import { DockerLogSource, LogStreamError, type LogFollow, type LogSource } from "./log-source";
import { errorMessage } from "../util";

const LINE_EVENT = "line";
const READ_ATTEMPTS = 3;

export interface StreamTimings {
  followerEndMs: number;
  retryPauseMs: number;
}

const DEFAULT_TIMINGS: StreamTimings = { followerEndMs: 15_000, retryPauseMs: 500 };

interface LogReading {
  offer(raw: string): boolean;
}

class LogBuffer {
  private readonly lines: LogLine[] = [];
  private known = new Map<string, number>();
  private containerStart = 0;

  get cursor(): number {
    return this.lines.length;
  }

  get start(): number {
    return this.containerStart;
  }

  startContainer(): void {
    this.containerStart = this.lines.length;
    this.known = new Map();
  }

  reading(): LogReading {
    const known = this.known;
    const seen = new Map<string, number>();
    return {
      offer: (raw) => {
        const line = parseLine(raw);
        if (line === null) return false;
        const copies = (seen.get(raw) ?? 0) + 1;
        seen.set(raw, copies);
        if (copies <= (known.get(raw) ?? 0)) return false;
        known.set(raw, copies);
        this.lines.push(line);
        return true;
      },
    };
  }

  between(from: number, to: number): LogLine[] {
    return this.lines.slice(from, to).sort(chronological);
  }

  since(floor: bigint | null): LogLine[] {
    const current = this.lines.slice(this.containerStart);
    return (floor === null ? current : current.filter((line) => line.key > floor)).sort(chronological);
  }
}

class UndeliveredLinesError extends LogStreamError {}

export type ContainerPresence = "present" | "not-created";

export class ContainerLogStream {
  private readonly container: string;
  private readonly source: LogSource;
  private readonly timings: StreamTimings;
  private readonly events = new EventEmitter();
  private readonly buffer = new LogBuffer();
  private id: string | null = null;
  private follower: LogFollow | null = null;
  private running: Promise<ContainerPresence> | null = null;
  private waiting: Promise<ContainerPresence> | null = null;

  constructor(container: string, source: LogSource, timings: StreamTimings = DEFAULT_TIMINGS) {
    this.container = container;
    this.source = source;
    this.timings = timings;
    this.events.setMaxListeners(0);
  }

  async attached(): Promise<ContainerPresence> {
    return this.follower === null ? this.reconciled() : "present";
  }

  async reconciled(): Promise<ContainerPresence> {
    this.waiting ??= this.readAfterCurrent();
    return this.waiting;
  }

  async lastMark(): Promise<string | null> {
    const last = await this.retried(async () => {
      const id = await this.source.containerId();
      return id === null ? [] : this.source.readLast(id);
    });
    const printed = last.map(parseLine).filter((line) => line !== null);
    return printed.reduce<LogLine | null>((latest, line) => (latest === null || line.key > latest.key ? line : latest), null)?.ts ?? null;
  }

  get cursor(): number {
    return this.buffer.cursor;
  }

  get containerStart(): number {
    return this.buffer.start;
  }

  between(from: number, to: number): LogLine[] {
    return this.buffer.between(from, to);
  }

  since(floor: bigint | null): LogLine[] {
    return this.buffer.since(floor);
  }

  async nextLine(withinMs: number): Promise<void> {
    let wake: () => void = () => undefined;
    const line = new Promise<void>((resolve) => {
      wake = resolve;
      this.events.once(LINE_EVENT, wake);
    });
    try {
      await Promise.race([line, cancellableDelay(withinMs)]);
    } finally {
      this.events.off(LINE_EVENT, wake);
    }
  }

  close(): void {
    this.follower?.stop();
    this.follower = null;
  }

  private async readAfterCurrent(): Promise<ContainerPresence> {
    await this.running?.catch(() => undefined);
    this.waiting = null;
    this.running = this.read();
    return this.running;
  }

  private async read(): Promise<ContainerPresence> {
    return this.retried(async () => {
      const id = await this.identify();
      if (id === null) return "not-created";
      this.keep(await this.source.readAll(id));
      if (this.follower === null) this.follow(id);
      return "present";
    });
  }

  private async retried<T>(read: () => Promise<T>): Promise<T> {
    for (let attempt = 1; ; attempt += 1) {
      try {
        return await read();
      } catch (error) {
        if (error instanceof UndeliveredLinesError || attempt >= READ_ATTEMPTS) throw new LogStreamError(`the console of ${this.container} could not be read: ${errorMessage(error)}`);
      }
      await pause(this.timings.retryPauseMs);
    }
  }

  private async identify(): Promise<string | null> {
    const id = await this.source.containerId();
    if (id === null && this.id !== null) throw new LogStreamError("its container is gone");
    if (id !== null && id !== this.id) {
      await this.drainFollower();
      if (this.id !== null) this.buffer.startContainer();
      this.id = id;
    }
    return id;
  }

  private keep(lines: readonly string[]): void {
    const reading = this.buffer.reading();
    for (const raw of lines) if (reading.offer(raw)) this.events.emit(LINE_EVENT);
  }

  private async drainFollower(): Promise<void> {
    const follower = this.follower;
    if (follower === null) return;
    const settled = new AbortController();
    const ended = await Promise.race([
      follower.ended.then(() => true),
      pause(this.timings.followerEndMs, false, { signal: settled.signal }).catch(() => false),
    ]);
    settled.abort();
    this.close();
    if (!ended) throw new UndeliveredLinesError("the log of its replaced container did not end, so its last lines may be missing");
  }

  private follow(id: string): void {
    const reading = this.buffer.reading();
    const follower = this.source.follow(id, (raw) => {
      if (reading.offer(raw)) this.events.emit(LINE_EVENT);
    });
    this.follower = follower;
    void follower.ended.then(() => {
      if (this.follower === follower) this.follower = null;
    });
  }
}

const streams = new Map<string, ContainerLogStream>();

export function logStreamOf(container: string): ContainerLogStream {
  const known = streams.get(container);
  if (known !== undefined) return known;
  const created = new ContainerLogStream(container, new DockerLogSource(container));
  streams.set(container, created);
  return created;
}

export function forgetLogStreams(containers: readonly string[] = [...streams.keys()]): void {
  for (const container of containers) {
    streams.get(container)?.close();
    streams.delete(container);
  }
}

process.once("exit", () => {
  forgetLogStreams();
});
