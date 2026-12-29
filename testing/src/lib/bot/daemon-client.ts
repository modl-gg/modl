import { spawn } from "node:child_process";
import { closeSync, mkdirSync, openSync, rmSync, statSync, utimesSync } from "node:fs";
import { join } from "node:path";
import { requestSignal } from "../cancellation";
import { runProcess } from "../process";
import { BOT_DAEMON_FILE, BOT_DAEMON_LOG, BOT_DAEMON_SPAWN_LOCK, HARNESS_ROOT, RUNTIME_DIR, SOURCE_DIR } from "../paths";
import { z } from "zod";
import { errnoCode, ownProcessAlive, readJson, sleep } from "../util";

export const BOT_DAEMON_TOKEN_HEADER = "x-modl-botd-token";

const SPAWN_LOCK_STALE_MS = 30_000;
const SPAWN_LOCK_REFRESH_MS = 5_000;
const HEALTH_TIMEOUT_MS = 3_000;
const LAST_CHANCE_TIMEOUT_MS = 15_000;
const DAEMON_START_TIMEOUT_MS = 15_000;
const OTHER_STARTER_TIMEOUT_MS = 60_000;
const DAEMON_POLL_MS = 150;
const EXIT_TIMEOUT_MS = 4_000;

export interface BotDaemonHome {
  directory: string;
  file: string;
  log: string;
  spawnLock: string;
  script: string;
}

export const HARNESS_BOT_DAEMON: BotDaemonHome = {
  directory: RUNTIME_DIR,
  file: BOT_DAEMON_FILE,
  log: BOT_DAEMON_LOG,
  spawnLock: BOT_DAEMON_SPAWN_LOCK,
  script: join(SOURCE_DIR, "botd.ts"),
};

export interface DaemonInfo {
  pid: number;
  port: number;
  token: string;
  startedAt: string;
}

const daemonReplySchema = z.object({
  ok: z.boolean(),
  result: z.unknown().optional(),
  error: z.string().optional(),
});

const daemonHealthSchema = z.object({ pid: z.unknown() });

const recordedDaemonSchema = z.object({
  pid: z.number(),
  port: z.number(),
  token: z.string(),
  startedAt: z.string().optional(),
});

type DaemonState = { kind: "absent" } | { kind: "running" | "unresponsive"; daemon: DaemonInfo };

export interface BotDaemonStatus {
  running: boolean;
  pid?: number;
  bots?: unknown;
}

async function call(daemon: DaemonInfo, method: string, route: string, body?: unknown, timeoutMs = 120_000): Promise<unknown> {
  const response = await fetch(`http://127.0.0.1:${daemon.port}${route}`, {
    method,
    headers: { "content-type": "application/json", [BOT_DAEMON_TOKEN_HEADER]: daemon.token },
    body: body === undefined ? null : JSON.stringify(body),
    signal: requestSignal(timeoutMs),
  });
  const reply = daemonReplySchema.parse(await response.json());
  if (!reply.ok) throw new Error(reply.error ?? `bot daemon ${route} failed`);
  return reply.result;
}

export class BotDaemonClient {
  private readonly home: BotDaemonHome;

  constructor(home: BotDaemonHome) {
    this.home = home;
  }

  private recordedDaemon(): DaemonInfo | null {
    const info = readJson(this.home.file, recordedDaemonSchema.nullable(), null);
    if (!info) return null;
    return { pid: info.pid, port: info.port, token: info.token, startedAt: info.startedAt ?? "" };
  }

  private async state(healthTimeoutMs = HEALTH_TIMEOUT_MS): Promise<DaemonState> {
    const daemon = this.recordedDaemon();
    if (daemon === null) return { kind: "absent" };
    if (await answersAs(daemon, healthTimeoutMs)) return { kind: "running", daemon };
    return (await this.stillRuns(daemon.pid)) ? { kind: "unresponsive", daemon } : { kind: "absent" };
  }

  private async stillRuns(pid: number): Promise<boolean> {
    if (!ownProcessAlive(pid)) return false;
    const command = await runProcess("ps", ["-ww", "-o", "command=", "-p", String(pid)], { allowFailure: true, timeoutMs: 10_000 });
    return command.stdout.includes(this.home.script);
  }

  private lockAge(): number | null {
    try {
      return Date.now() - statSync(this.home.spawnLock).mtimeMs;
    } catch {
      return null;
    }
  }

  private acquireSpawnLock(): boolean {
    for (let attempt = 0; attempt < 3; attempt += 1) {
      try {
        closeSync(openSync(this.home.spawnLock, "wx"));
        return true;
      } catch (error) {
        if (errnoCode(error) !== "EEXIST") throw error;
        const age = this.lockAge();
        if (age !== null && age < SPAWN_LOCK_STALE_MS) return false;
        rmSync(this.home.spawnLock, { force: true });
      }
    }
    return false;
  }

  private spawnDaemon(): void {
    rmSync(this.home.file, { force: true });
    const log = openSync(this.home.log, "a");
    const child = spawn(process.execPath, ["--import", "tsx", this.home.script], {
      cwd: HARNESS_ROOT,
      detached: true,
      stdio: ["ignore", log, log],
    });
    child.unref();
    closeSync(log);
  }

  private refreshSpawnLock(): void {
    const now = new Date();
    try {
      utimesSync(this.home.spawnLock, now, now);
    } catch (error) {
      if (errnoCode(error) !== "ENOENT") throw error;
    }
  }

  private async awaitDaemon(timeoutMs: number): Promise<DaemonInfo> {
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      await sleep(DAEMON_POLL_MS);
      const state = await this.state();
      if (state.kind === "running") return state.daemon;
    }
    throw new Error(`bot daemon did not start (see ${this.home.log})`);
  }

  private async ensureDaemon(): Promise<DaemonInfo> {
    const state = await this.state();
    if (state.kind === "running") return state.daemon;
    mkdirSync(this.home.directory, { recursive: true });
    if (!this.acquireSpawnLock()) return this.awaitDaemon(OTHER_STARTER_TIMEOUT_MS);
    const refresh = setInterval(() => {
      this.refreshSpawnLock();
    }, SPAWN_LOCK_REFRESH_MS);
    try {
      return await this.startDaemon();
    } finally {
      clearInterval(refresh);
      rmSync(this.home.spawnLock, { force: true });
    }
  }

  private async startDaemon(): Promise<DaemonInfo> {
    const state = await this.state(LAST_CHANCE_TIMEOUT_MS);
    if (state.kind === "running") return state.daemon;
    if (state.kind === "unresponsive" && !(await this.end(state.daemon, false))) {
      throw new Error(`the bot daemon (pid ${String(state.daemon.pid)}) does not answer and could not be stopped`);
    }
    this.spawnDaemon();
    return this.awaitDaemon(DAEMON_START_TIMEOUT_MS);
  }

  private async end(daemon: DaemonInfo, answers: boolean): Promise<boolean> {
    if (answers) await call(daemon, "POST", "/shutdown", {}, HEALTH_TIMEOUT_MS).catch(() => undefined);
    const stopped = (answers && (await awaitExit(daemon.pid, EXIT_TIMEOUT_MS)))
      || (await signalledExit(daemon.pid, "SIGTERM"))
      || (await signalledExit(daemon.pid, "SIGKILL"));
    if (stopped) rmSync(this.home.file, { force: true });
    return stopped;
  }

  async request(method: string, route: string, body?: unknown, timeoutMs?: number): Promise<unknown> {
    return call(await this.ensureDaemon(), method, route, body, timeoutMs);
  }

  async status(): Promise<BotDaemonStatus> {
    const state = await this.state();
    if (state.kind === "absent") return { running: false };
    if (state.kind === "unresponsive") return { running: true, pid: state.daemon.pid };
    return { running: true, pid: state.daemon.pid, bots: await call(state.daemon, "GET", "/bots") };
  }

  async stop(): Promise<{ wasRunning: boolean; stopped: boolean }> {
    const state = await this.state();
    if (state.kind === "absent") {
      rmSync(this.home.file, { force: true });
      return { wasRunning: false, stopped: true };
    }
    return { wasRunning: true, stopped: await this.end(state.daemon, state.kind === "running") };
  }

  async running(): Promise<boolean> {
    return (await this.state()).kind !== "absent";
  }
}

async function answersAs(daemon: DaemonInfo, timeoutMs: number): Promise<boolean> {
  try {
    const health = daemonHealthSchema.parse(await call(daemon, "GET", "/health", undefined, timeoutMs));
    return health.pid === daemon.pid;
  } catch {
    return false;
  }
}

function sendSignal(pid: number, signal: "SIGTERM" | "SIGKILL"): void {
  try {
    process.kill(pid, signal);
  } catch (error) {
    const code = errnoCode(error);
    if (code !== "ESRCH" && code !== "EPERM") throw error;
  }
}

async function awaitExit(pid: number, timeoutMs: number): Promise<boolean> {
  for (let waited = 0; waited < timeoutMs && ownProcessAlive(pid); waited += 100) await sleep(100);
  return !ownProcessAlive(pid);
}

async function signalledExit(pid: number, signal: "SIGTERM" | "SIGKILL"): Promise<boolean> {
  sendSignal(pid, signal);
  return awaitExit(pid, EXIT_TIMEOUT_MS);
}

const harnessDaemon = new BotDaemonClient(HARNESS_BOT_DAEMON);

export async function botRequest(method: string, route: string, body?: unknown, timeoutMs?: number): Promise<unknown> {
  return harnessDaemon.request(method, route, body, timeoutMs);
}

export async function botDaemonStatus(): Promise<BotDaemonStatus> {
  return harnessDaemon.status();
}

export async function stopBotDaemon(): Promise<{ wasRunning: boolean; stopped: boolean }> {
  return harnessDaemon.stop();
}

export async function botDaemonRunning(): Promise<boolean> {
  return harnessDaemon.running();
}
