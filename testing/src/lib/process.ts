import { spawn } from "node:child_process";
import { basename } from "node:path";
import { cancellationError, currentSignal } from "./cancellation";

export interface CommandResult {
  code: number;
  stdout: string;
  stderr: string;
  timedOut: boolean;
}

export interface RunOptions {
  allowFailure?: boolean;
  timeoutMs?: number;
  input?: string;
  cwd?: string;
  env?: Readonly<Record<string, string>>;
  onOutput?: () => void;
}

const DEFAULT_TIMEOUT_MS = 120_000;
const FAILURE_DETAIL_CHARS = 3000;

export class ProcessError extends Error {}

export class ProcessTimeoutError extends ProcessError {}

export async function runProcess(command: string, args: string[], options: RunOptions = {}): Promise<CommandResult> {
  const timeoutMs = options.timeoutMs ?? DEFAULT_TIMEOUT_MS;
  const label = `${basename(command)} ${args.join(" ")}`;
  const signal = currentSignal();
  if (signal?.aborted) return Promise.reject(cancellationError(signal));
  return new Promise((resolve, reject) => {
    const child = spawn(command, args, {
      stdio: ["pipe", "pipe", "pipe"],
      ...(options.cwd === undefined ? {} : { cwd: options.cwd }),
      ...(options.env === undefined ? {} : { env: { ...process.env, ...options.env } }),
      ...(signal ? { signal } : {}),
    });
    const stdout: Buffer[] = [];
    const stderr: Buffer[] = [];
    let timedOut = false;
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill("SIGKILL");
    }, timeoutMs);
    child.stdout.on("data", (chunk: Buffer) => {
      stdout.push(chunk);
      options.onOutput?.();
    });
    child.stderr.on("data", (chunk: Buffer) => stderr.push(chunk));
    child.once("error", (error) => {
      clearTimeout(timer);
      if (signal?.aborted) reject(cancellationError(signal));
      else reject(new ProcessError(`${label} failed to start: ${error.message}`));
    });
    child.once("close", (code) => {
      clearTimeout(timer);
      if (signal?.aborted) {
        reject(cancellationError(signal));
        return;
      }
      const result: CommandResult = {
        code: code ?? -1,
        stdout: Buffer.concat(stdout).toString("utf8"),
        stderr: Buffer.concat(stderr).toString("utf8"),
        timedOut,
      };
      if (result.code !== 0 && !options.allowFailure) {
        const detail = (result.stderr || result.stdout).trim().slice(-FAILURE_DETAIL_CHARS);
        if (result.timedOut) reject(new ProcessTimeoutError(`${label} timed out after ${String(timeoutMs)} ms: ${detail}`));
        else reject(new ProcessError(`${label} exited ${String(result.code)}: ${detail}`));
        return;
      }
      resolve(result);
    });
    child.stdin.on("error", (error) => {
      if (!isBrokenPipe(error)) stderr.push(Buffer.from(`${error.message}\n`));
    });
    child.stdin.end(options.input ?? "");
  });
}

function isBrokenPipe(error: Error): boolean {
  return "code" in error && error.code === "EPIPE";
}
