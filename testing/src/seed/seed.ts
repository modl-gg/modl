import { execFileSync } from "node:child_process";
import { cpSync, existsSync, mkdirSync, readdirSync, renameSync } from "node:fs";
import { join } from "node:path";
import { cancellable, requestSignal, uncancelled } from "../lib/cancellation";
import { pluginCredentialHeaders } from "../lib/panel/http";
import { interruptOnSignal, SignalInterruption } from "../lib/interruption";
import { createLogger } from "../lib/log";
import { HARNESS_ROOT, REPO_ROOT } from "../lib/paths";
import { portInUse } from "../lib/docker/ports";
import { errorMessage, removePath } from "../lib/util";
import { SHOTS_OWNER_EMAIL, ShotsBackend } from "../shots/backend";
import { AUTOMOD_DELAY_MS } from "../shots/automod";
import { historyStartBefore, playHistory } from "../shots/dataset";
import { HISTORY_DAYS, planDataset, realClock, seedPlayers, type MinecraftTarget } from "./dataset";

const DEV_PORT = 18080;
const DEV_PANEL_URL = "http://localhost:3000";
const DEV_DATA = join(REPO_ROOT, "dev", ".data");
const DEV_DATABASE = join(DEV_DATA, "database", "modl.db");
const SEED_HOME = join(HARNESS_ROOT, ".seed");
const SEED_STAGING = join(SEED_HOME, "staging");
const DEV_BACKUPS = join(SEED_HOME, "dev-backups");
const KEPT_BACKUPS = 3;
const LIVE_REQUEST_TIMEOUT_MS = 60_000;
const SKIPPED_DATA = ["tmp"];
const log = createLogger("seed");

interface SeedFlags {
  live: boolean;
  replace: boolean;
}

function parseFlags(args: readonly string[]): SeedFlags {
  const known = new Set(["--live", "--replace"]);
  for (const arg of args) {
    if (!known.has(arg)) throw new Error(`unknown option ${arg}; use --live or --replace`);
  }
  const flags = { live: args.includes("--live"), replace: args.includes("--replace") };
  if (flags.live && flags.replace) throw new Error("--replace applies only to the history seed, not to --live");
  const targeted = process.env["MODL_SEED_URL"] !== undefined || process.env["MODL_SEED_API_KEY"] !== undefined;
  if (!flags.live && targeted) throw new Error("MODL_SEED_URL and MODL_SEED_API_KEY apply only to --live");
  return flags;
}

function devDataPresent(): boolean {
  return existsSync(DEV_DATA) && readdirSync(DEV_DATA).length > 0;
}

async function requireDevBackendStopped(): Promise<void> {
  if (await portInUse(DEV_PORT)) {
    throw new Error(`something listens on port ${String(DEV_PORT)}; stop dev/server.sh first (or use --live to seed the running backend at the current time)`);
  }
}

function requireReplaceable(flags: SeedFlags): void {
  if (devDataPresent() && !flags.replace) {
    throw new Error(`${DEV_DATA} already holds data; rerun with --replace to move it to ${DEV_BACKUPS} first`);
  }
}

function backUpDevData(): string {
  const backup = join(DEV_BACKUPS, new Date().toISOString().replace(/[:.]/g, "-"));
  mkdirSync(DEV_BACKUPS, { recursive: true });
  renameSync(DEV_DATA, backup);
  const backups = readdirSync(DEV_BACKUPS).sort();
  for (const stale of backups.slice(0, Math.max(0, backups.length - KEPT_BACKUPS))) removePath(join(DEV_BACKUPS, stale));
  return backup;
}

function stageHistory(dataDir: string): void {
  const skipped = new Set(SKIPPED_DATA.map((name) => join(dataDir, name)));
  removePath(SEED_STAGING);
  cpSync(dataDir, SEED_STAGING, { recursive: true, filter: (source) => !skipped.has(source) });
}

async function installHistory(flags: SeedFlags): Promise<void> {
  await requireDevBackendStopped();
  requireReplaceable(flags);
  if (devDataPresent()) {
    const backup = backUpDevData();
    log.info(`moved the previous dev data to ${backup}`);
  } else {
    removePath(DEV_DATA);
  }
  renameSync(SEED_STAGING, DEV_DATA);
}

async function seedHistory(flags: SeedFlags): Promise<void> {
  await requireDevBackendStopped();
  requireReplaceable(flags);
  const end = Date.now() - AUTOMOD_DELAY_MS;
  log.info(`playing ${String(HISTORY_DAYS)} days of history for ${String(seedPlayers().length)} players on a panel with a faked clock (a few minutes; needs Docker and ./gradlew dist)`);
  const backend = await ShotsBackend.open(log);
  try {
    await playHistory(backend, { start: historyStartBefore(end), end });
  } catch (error) {
    await uncancelled(async () => backend.stop());
    throw error;
  }
  try {
    stageHistory(backend.dataDir);
    await installHistory(flags);
  } finally {
    removePath(SEED_STAGING);
  }
  log.info(`${DEV_DATA} now holds the seeded history; start dev/server.sh and dev/panel.sh, then sign in at ${DEV_PANEL_URL} as ${SHOTS_OWNER_EMAIL} with the code the dev/server.sh log prints`);
  log.info("the seeded instance has its own API key; reconnect any Minecraft server that used the previous one");
}

function apiKey(): string {
  const fromEnv = process.env["MODL_SEED_API_KEY"];
  if (fromEnv) return fromEnv;
  return execFileSync("sqlite3", ["-readonly", DEV_DATABASE, "select api_key from modl_instance;"], { encoding: "utf8" }).trim();
}

const PROTOBUF = "application/x-protobuf";

class LenientTarget implements MinecraftTarget {
  private failures = 0;
  private readonly counts = new Map<string, number>();
  private readonly key: string;
  private readonly baseUrl: string;

  constructor(baseUrl: string, key: string) {
    this.baseUrl = baseUrl;
    this.key = key;
  }

  async post(path: string, body: unknown, label: string): Promise<unknown> {
    const response = await fetch(`${this.baseUrl}${path}`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...pluginCredentialHeaders(this.key) },
      body: JSON.stringify(body),
      signal: requestSignal(LIVE_REQUEST_TIMEOUT_MS),
    });
    const text = await response.text();
    if (!response.ok) {
      this.failures += 1;
      log.warn(`${label} failed (${String(response.status)}): ${text.slice(0, 200)}`);
      return null;
    }
    this.counts.set(label, (this.counts.get(label) ?? 0) + 1);
    if (text === "") return null;
    const parsed: unknown = JSON.parse(text);
    return parsed;
  }

  async postProtobuf(path: string, body: Uint8Array, label: string): Promise<Uint8Array | null> {
    const response = await fetch(`${this.baseUrl}${path}`, {
      method: "POST",
      headers: { "Content-Type": PROTOBUF, Accept: PROTOBUF, ...pluginCredentialHeaders(this.key) },
      body: new Uint8Array(body),
      signal: requestSignal(LIVE_REQUEST_TIMEOUT_MS),
    });
    const bytes = new Uint8Array(await response.arrayBuffer());
    if (!response.ok) {
      this.failures += 1;
      log.warn(`${label} failed (${String(response.status)})`);
      return null;
    }
    this.counts.set(label, (this.counts.get(label) ?? 0) + 1);
    return bytes;
  }

  async putUpload(url: string, headers: Readonly<Record<string, string>>, body: Buffer, label: string): Promise<boolean> {
    const response = await fetch(new URL(url, this.baseUrl), { method: "PUT", headers: { ...headers }, body: new Uint8Array(body), signal: requestSignal(LIVE_REQUEST_TIMEOUT_MS) });
    await response.arrayBuffer();
    if (!response.ok) {
      this.failures += 1;
      log.warn(`${label} failed (${String(response.status)})`);
      return false;
    }
    this.counts.set(label, (this.counts.get(label) ?? 0) + 1);
    return true;
  }

  summary(): void {
    for (const [label, count] of this.counts) log.info(`${label}: ${String(count)}`);
    if (this.failures === 0) {
      log.info("Done.");
      return;
    }
    log.warn(`Done with ${String(this.failures)} failed requests.`);
    process.exitCode = 1;
  }
}

async function seedLive(): Promise<void> {
  const baseUrl = process.env["MODL_SEED_URL"] ?? `http://localhost:${String(DEV_PORT)}`;
  const target = new LenientTarget(baseUrl, apiKey());
  log.info(`Seeding ${baseUrl} with ${String(seedPlayers().length)} players at the current time...`);
  await planDataset({ minecraft: target, panel: null, end: Date.now() }).play(realClock);
  target.summary();
}

async function main(): Promise<void> {
  const interruption = new AbortController();
  const releaseSignals = interruptOnSignal(interruption, log);
  try {
    const flags = parseFlags(process.argv.slice(2));
    await cancellable(interruption.signal, async () => (flags.live ? seedLive() : seedHistory(flags)));
  } catch (error) {
    log.error(errorMessage(error));
    const reason: unknown = interruption.signal.reason;
    process.exitCode = reason instanceof SignalInterruption ? reason.exitCode : 1;
  } finally {
    releaseSignals();
  }
}

await main();
