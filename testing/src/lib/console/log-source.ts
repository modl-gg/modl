import { spawn, type ChildProcess } from "node:child_process";
import { Socket } from "node:net";
import type { Readable } from "node:stream";
import { StringDecoder } from "node:string_decoder";
import { uncancelled } from "../cancellation";
import { runDocker } from "../docker/docker";
import { errorMessage } from "../util";

export class LogStreamError extends Error {}

export interface LogFollow {
  readonly ended: Promise<void>;
  stop(): void;
}

export interface LogSource {
  containerId(): Promise<string | null>;
  readAll(id: string): Promise<string[]>;
  readLast(id: string): Promise<string[]>;
  follow(id: string, onLine: (raw: string) => void): LogFollow;
}

const READ_TIMEOUT_MS = 60_000;

export class LineSplitter {
  private readonly decoder = new StringDecoder("utf8");
  private readonly onLine: (raw: string) => void;
  private rest = "";

  constructor(onLine: (raw: string) => void) {
    this.onLine = onLine;
  }

  write(chunk: Buffer): void {
    const parts = `${this.rest}${this.decoder.write(chunk)}`.split("\n");
    this.rest = parts.pop() ?? "";
    for (const part of parts) this.onLine(part);
  }
}

async function docker(args: string[]): Promise<string[]> {
  try {
    const { stdout, stderr } = await uncancelled(async () => runDocker(args, { timeoutMs: READ_TIMEOUT_MS }));
    return [...stdout.split("\n"), ...stderr.split("\n")];
  } catch (error) {
    throw new LogStreamError(errorMessage(error));
  }
}

function splitInto(stream: Readable, onLine: (raw: string) => void): void {
  const splitter = new LineSplitter(onLine);
  stream.on("data", (chunk: Buffer) => {
    splitter.write(chunk);
  });
}

function letProcessExit(child: ChildProcess): void {
  child.unref();
  for (const stream of [child.stdout, child.stderr]) if (stream instanceof Socket) stream.unref();
}

export class DockerLogSource implements LogSource {
  private readonly container: string;

  constructor(container: string) {
    this.container = container;
  }

  async containerId(): Promise<string | null> {
    const listed = await docker(["ps", "--all", "--no-trunc", "--filter", `name=${this.container}`, "--format", "{{.ID}} {{.Names}}"]);
    const own = listed.map((line) => line.trim().split(" ")).find(([, names = ""]) => names.split(",").includes(this.container));
    return own?.[0] ?? null;
  }

  async readAll(id: string): Promise<string[]> {
    return docker(["logs", "--timestamps", id]);
  }

  async readLast(id: string): Promise<string[]> {
    return docker(["logs", "--timestamps", "--tail", "1", id]);
  }

  follow(id: string, onLine: (raw: string) => void): LogFollow {
    const child = spawn("docker", ["logs", "--timestamps", "--follow", id], { stdio: ["ignore", "pipe", "pipe"] });
    letProcessExit(child);
    splitInto(child.stdout, onLine);
    splitInto(child.stderr, onLine);
    const ended = new Promise<void>((resolve) => {
      child.once("error", () => {
        resolve();
      });
      child.once("close", () => {
        resolve();
      });
    });
    return {
      ended,
      stop: () => {
        child.kill("SIGKILL");
      },
    };
  }
}
