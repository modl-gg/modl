import { createHash } from "node:crypto";
import { cpSync, existsSync, readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { z } from "zod";
import { HttpStatus, type HttpResult, type SessionCredentials } from "../lib/panel/http";
import type { Logger } from "../lib/log";
import { REPO_ROOT, SOURCE_DIR } from "../lib/paths";
import { productVersion } from "../lib/product";
import { readJson, removePath, writeJson } from "../lib/util";
import { DAY_MS, HISTORY_DAYS, planDataset, type MinecraftTarget, type PanelTarget, type SeedClock } from "../seed/dataset";
import { AUTOMOD_DELAY_MS, seedAutomodTickets } from "./automod";
import type { ShotsBackend } from "./backend";
import { SHOTS_DATASETS } from "./paths";

export const VIRTUAL_NOW = Date.parse("2026-06-15T14:00:00.000Z");
const SEED_END = VIRTUAL_NOW - 10 * 60_000;
const BOOT_LEAD_MS = 2 * 60_000;
export const DATASET_SOURCES: readonly string[] = [
  "seed/dataset.ts",
  "shots/automod.ts",
  "shots/dataset.ts",
  "lib/ai/ai-contract.ts",
  "lib/ai/ai-stub.ts",
  "lib/panel/instance.ts",
  "lib/ai/live-contract.ts",
  "lib/panel/minecraft-api.ts",
  "lib/panel/setup-choices.ts",
  "lib/stored-zip.ts",
  "lib/voice/voice-clip-fixture.ts",
  "lib/voice/voice-evidence-settings.ts",
];
export const DATASET_NEUTRAL_SOURCES: Readonly<Record<string, string>> = {
  "lib/contract/contract.ts": "the dataset takes only request paths from it",
  "lib/panel/http.ts": "sends requests and reads answers",
  "lib/util.ts": "waits and other helpers",
};
const PRODUCT_SOURCES = [
  "backend/src/main/java/gg/modl/backend/server/service/ServerProvisioningService.java",
  "backend/src/main/java/gg/modl/backend/ai/settings/AIModerationSettings.java",
  "backend/src/main/java/gg/modl/backend/punishment/type/DefaultPunishmentTypes.java",
  "backend/src/main/java/gg/modl/backend/ticket/settings/DefaultQuickResponses.java",
  "backend/src/main/java/gg/modl/backend/ticket/settings/DefaultTicketForms.java",
  "backend/src/main/java/gg/modl/backend/ticket/settings/DefaultTicketLabels.java",
  "backend/src/main/java/gg/modl/backend/ticket/settings/StaffPosition.java",
  "backend/src/main/java/gg/modl/backend/punishment/type/PunishmentTypeCatalog.java",
  "backend/src/main/java/gg/modl/backend/punishment/type/PunishmentTypeEditor.java",
  "backend/src/main/java/gg/modl/backend/role/service/RoleService.java",
  "backend/src/main/java/gg/modl/backend/role/service/PermissionService.java",
  "backend/src/main/java/gg/modl/backend/knowledgebase/data/StarterArticles.java",
  "backend/src/test/resources/golden/acknowledgement-texts.txt",
  "libs/voice-format/src/test/resources/gg/modl/voice/format/golden-v1.modlvoice",
].map((file) => join(REPO_ROOT, file));
const MIGRATIONS = join(REPO_ROOT, "backend", "src", "main", "resources", "db", "migration", "sqlite");

const DATASET_META = z.object({
  key: z.string(),
  port: z.number().int(),
  cookies: z.record(z.string(), z.string()),
  sessionKey: z.string().nullable(),
  apiKey: z.string(),
  builtAt: z.string(),
});

export type DatasetMeta = z.infer<typeof DATASET_META>;

export interface Dataset {
  dir: string;
  meta: DatasetMeta;
  rebuilt: boolean;
}

function filesUnder(dir: string): string[] {
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile())
    .map((entry) => join(entry.parentPath, entry.name))
    .sort();
}

export function datasetKey(): string {
  const hash = createHash("sha256").update(productVersion());
  for (const source of [...DATASET_SOURCES.map((file) => join(SOURCE_DIR, file)), ...PRODUCT_SOURCES]) hash.update(readFileSync(source));
  for (const file of filesUnder(MIGRATIONS)) hash.update(relative(MIGRATIONS, file)).update(readFileSync(file));
  return hash.digest("hex").slice(0, 16);
}

function requireSuccess(result: HttpResult, label: string): unknown {
  if (result.status < HttpStatus.ok || result.status >= 300) {
    throw new Error(`${label}: ${result.method} ${result.path} answered ${String(result.status)}: ${result.text.slice(0, 300)}`);
  }
  return result.json;
}

class StrictTargets implements MinecraftTarget, PanelTarget {
  private readonly backend: ShotsBackend;

  constructor(backend: ShotsBackend) {
    this.backend = backend;
  }

  async post(path: string, body: unknown, label: string): Promise<unknown> {
    return this.send(label, async () => this.backend.instance().apiWithCredentials(path, { method: "POST", json: body, auth: "api-key" }));
  }

  async postProtobuf(path: string, body: Uint8Array, label: string): Promise<Uint8Array> {
    const result = await this.backend.request(async () =>
      this.backend.instance().apiWithCredentials(path, { method: "POST", protobuf: body, auth: "api-key" }));
    requireSuccess(result, label);
    return result.bytes;
  }

  async putUpload(url: string, headers: Readonly<Record<string, string>>, body: Buffer, label: string): Promise<boolean> {
    const result = await this.backend.request(async () =>
      this.backend.instance().http.request(url, { method: "PUT", octets: body, headers: { ...headers }, auth: "none" }));
    requireSuccess(result, label);
    return true;
  }

  async get(path: string, label: string): Promise<unknown> {
    return this.send(label, async () => this.backend.instance().apiWithCredentials(path));
  }

  async put(path: string, body: unknown, label: string): Promise<unknown> {
    return this.send(label, async () => this.backend.instance().apiWithCredentials(path, { method: "PUT", json: body }));
  }

  async patch(path: string, body: unknown, label: string): Promise<unknown> {
    return this.send(label, async () => this.backend.instance().apiWithCredentials(path, { method: "PATCH", json: body }));
  }

  async postPublic(path: string, body: unknown, label: string): Promise<unknown> {
    return this.send(label, async () => this.backend.instance().http.request(path, { method: "POST", json: body, auth: "none" }));
  }

  private async send(label: string, request: () => Promise<HttpResult>): Promise<unknown> {
    return requireSuccess(await this.backend.request(request), label);
  }
}

function fakeClock(backend: ShotsBackend): SeedClock {
  return { advanceTo: async (virtualMs) => backend.advanceClockTo(virtualMs) };
}

export function bootTime(): number {
  return VIRTUAL_NOW - BOOT_LEAD_MS;
}

export interface HistoryPeriod {
  start: number;
  end: number;
}

export interface PlayedHistory {
  credentials: SessionCredentials;
  apiKey: string;
}

export function historyStartBefore(anchor: number): number {
  return anchor - (HISTORY_DAYS + 1) * DAY_MS;
}

export async function playHistory(backend: ShotsBackend, period: HistoryPeriod): Promise<PlayedHistory> {
  await backend.start({ kind: "fresh" }, period.start);
  const instance = backend.instance();
  await backend.withRateLimitRetry(async () => instance.ensureOwnerSession());
  await backend.withRateLimitRetry(async () => instance.completeOpenSteps());
  await backend.withRateLimitRetry(async () => instance.revealApiKey());
  const targets = new StrictTargets(backend);
  await planDataset({ minecraft: targets, panel: targets, end: period.end }).play(fakeClock(backend));
  await seedAutomodTickets(backend, period.end + AUTOMOD_DELAY_MS);
  await backend.withRateLimitRetry(async () => instance.ensureOwnerSession());
  const credentials = instance.http.credentials();
  const apiKey = instance.apiKey;
  if (apiKey === null) throw new Error("the dataset build has no API key");
  await backend.stop();
  return { credentials, apiKey };
}

async function build(backend: ShotsBackend, key: string, logger: Logger): Promise<Dataset> {
  const dir = join(SHOTS_DATASETS, key);
  logger.info(`building the screenshot dataset ${key} (a few minutes, once per seed or migration change)`);
  const { credentials, apiKey } = await playHistory(backend, { start: historyStartBefore(VIRTUAL_NOW), end: SEED_END });
  removePath(dir);
  cpSync(backend.dataDir, join(dir, "data"), { recursive: true });
  const meta: DatasetMeta = { key, port: backend.port, cookies: credentials.cookies, sessionKey: credentials.sessionKey, apiKey, builtAt: new Date().toISOString() };
  writeJson(join(dir, "meta.json"), meta);
  return { dir: join(dir, "data"), meta, rebuilt: true };
}

function readMeta(key: string): DatasetMeta | null {
  return readJson(join(SHOTS_DATASETS, key, "meta.json"), DATASET_META.nullable(), null);
}

export function datasetPort(): number | null {
  return readMeta(datasetKey())?.port ?? null;
}

export async function ensureDataset(backend: ShotsBackend, logger: Logger, options: { rebuild: boolean }): Promise<Dataset> {
  const key = datasetKey();
  const dir = join(SHOTS_DATASETS, key);
  const meta = readMeta(key);
  const usable = meta !== null && existsSync(join(dir, "data"));
  if (!options.rebuild && usable && meta.port === backend.port) return { dir: join(dir, "data"), meta, rebuilt: false };
  if (!options.rebuild && usable) logger.info(`the screenshot dataset links to port ${String(meta.port)}, which is busy; rebuilding it on port ${String(backend.port)}`);
  for (const stale of existsSync(SHOTS_DATASETS) ? readdirSync(SHOTS_DATASETS) : []) removePath(join(SHOTS_DATASETS, stale));
  return build(backend, key, logger);
}
