import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { parseEnv } from "node:util";
import { z } from "zod";
import { HARNESS_VERSION } from "./harness";
import type { LogLevel } from "./log";
import { HARNESS_ROOT } from "./paths";

export interface MemoryProfile {
  limit: string;
  nonHeapMb: number;
}

export interface HarnessSettings {
  ownerEmail: string;
  ownerPlayer: string;
  serverName: string;
  botVersionOverride: string | null;
  embeddedHost: MemoryProfile;
  memberHost: MemoryProfile;
  remotePaper: MemoryProfile;
  backendHeapMb: number;
  pidsLimit: number;
  cpuBudget: number | null;
  tmpSize: string;
  bootTimeoutMs: number;
  botJoinTimeoutMs: number;
  artifactSeedDir: string | null;
  pluginJarOverride: string | null;
  serverJarOverride: string | null;
  embeddedArchiveOverride: string | null;
  userAgent: string;
  logLevel: LogLevel;
}

const SHELL_ONLY_NAMES: ReadonlySet<string> = new Set([
  "MODL_REPO_ROOT",
  "MODL_DEVNET_HOME",
  "MODL_DEVNET_PROJECT",
  "MODL_STAGING_HOME",
  "MODL_SEED_URL",
  "MODL_SEED_API_KEY",
]);
const PROCESS_NAMES: ReadonlySet<string> = new Set(["MODL_TEST_LANE", "MODL_TEST_SLOT"]);
const LOG_LEVEL = z.enum(["debug", "info", "warn", "error"]);
const WHOLE_NUMBER = /^[1-9]\d*$/;

const OPTIONAL_TEXT = z
  .string()
  .optional()
  .transform((value) => {
    const trimmed = value?.trim() ?? "";
    return trimmed === "" ? null : trimmed;
  });

function text(fallback: string) {
  return OPTIONAL_TEXT.transform((value) => value ?? fallback);
}

function wholeNumber(fallback: number) {
  return OPTIONAL_TEXT.transform((value, context) => {
    if (value === null) return fallback;
    if (WHOLE_NUMBER.test(value)) return Number(value);
    context.addIssue("a positive whole number");
    return z.NEVER;
  });
}

const OPTIONAL_POSITIVE_NUMBER = OPTIONAL_TEXT.transform((value, context) => {
  if (value === null) return null;
  const parsed = Number(value);
  if (Number.isFinite(parsed) && parsed > 0) return parsed;
  context.addIssue("a positive number");
  return z.NEVER;
});

const LOG_LEVEL_SETTING = OPTIONAL_TEXT.transform((value, context) => {
  if (value === null) return LOG_LEVEL.enum.info;
  const level = LOG_LEVEL.safeParse(value.toLowerCase());
  if (level.success) return level.data;
  context.addIssue(`one of ${LOG_LEVEL.options.join(", ")}`);
  return z.NEVER;
});

const ENVIRONMENT = z.object({
  MODL_TEST_OWNER_EMAIL: text("owner@modl.test"),
  MODL_TEST_OWNER_PLAYER: text("ModlOwner"),
  MODL_TEST_SERVER_NAME: text("modl test server"),
  MODL_TEST_BOT_VERSION: OPTIONAL_TEXT,
  MODL_TEST_EMBEDDED_MEMORY: text("3g"),
  MODL_TEST_EMBEDDED_NON_HEAP_MB: wholeNumber(1536),
  MODL_TEST_MEMBER_MEMORY: text("2g"),
  MODL_TEST_MEMBER_NON_HEAP_MB: wholeNumber(768),
  MODL_TEST_REMOTE_PAPER_MEMORY: text("2g"),
  MODL_TEST_REMOTE_PAPER_NON_HEAP_MB: wholeNumber(768),
  MODL_TEST_BACKEND_HEAP_MB: wholeNumber(1024),
  MODL_TEST_PIDS_LIMIT: wholeNumber(512),
  MODL_TEST_CPUS: OPTIONAL_POSITIVE_NUMBER,
  MODL_TEST_TMP_SIZE: text("100m"),
  MODL_TEST_BOOT_TIMEOUT_MS: wholeNumber(300_000),
  MODL_TEST_BOT_JOIN_TIMEOUT_MS: wholeNumber(45_000),
  MODL_TEST_ARTIFACT_SEED_DIR: OPTIONAL_TEXT,
  MODL_TEST_PLUGIN_JAR: OPTIONAL_TEXT,
  MODL_TEST_SERVER_JAR: OPTIONAL_TEXT,
  MODL_TEST_EMBEDDED_ARCHIVE: OPTIONAL_TEXT,
  MODL_TEST_LOG_LEVEL: LOG_LEVEL_SETTING,
});

type EnvironmentValues = Readonly<Record<string, string | undefined>>;

function envFileProblem(name: string): string | null {
  if (SHELL_ONLY_NAMES.has(name)) return `${name} has no effect in .env, set it in the shell`;
  if (PROCESS_NAMES.has(name)) return `${name} has no effect in .env: it names the lane of one process, set it in the shell of that process`;
  return Object.hasOwn(ENVIRONMENT.shape, name) ? null : `unknown setting ${name} in .env (valid: ${Object.keys(ENVIRONMENT.shape).join(", ")})`;
}

export function checkEnvFile(content: string): void {
  const problems = Object.keys(parseEnv(content)).map(envFileProblem).filter((problem) => problem !== null);
  if (problems.length > 0) throw new Error(problems.join("\n"));
}

export function parseSettings(values: EnvironmentValues): HarnessSettings {
  const parsed = ENVIRONMENT.safeParse(values);
  if (!parsed.success) {
    throw new Error(parsed.error.issues.map(({ path, message }) => `${path.join(".")} must be ${message}, not "${values[path.join(".")] ?? ""}"`).join("\n"));
  }
  const environment = parsed.data;
  return {
    ownerEmail: environment.MODL_TEST_OWNER_EMAIL,
    ownerPlayer: environment.MODL_TEST_OWNER_PLAYER,
    serverName: environment.MODL_TEST_SERVER_NAME,
    botVersionOverride: environment.MODL_TEST_BOT_VERSION,
    embeddedHost: { limit: environment.MODL_TEST_EMBEDDED_MEMORY, nonHeapMb: environment.MODL_TEST_EMBEDDED_NON_HEAP_MB },
    memberHost: { limit: environment.MODL_TEST_MEMBER_MEMORY, nonHeapMb: environment.MODL_TEST_MEMBER_NON_HEAP_MB },
    remotePaper: { limit: environment.MODL_TEST_REMOTE_PAPER_MEMORY, nonHeapMb: environment.MODL_TEST_REMOTE_PAPER_NON_HEAP_MB },
    backendHeapMb: environment.MODL_TEST_BACKEND_HEAP_MB,
    pidsLimit: environment.MODL_TEST_PIDS_LIMIT,
    cpuBudget: environment.MODL_TEST_CPUS,
    tmpSize: environment.MODL_TEST_TMP_SIZE,
    bootTimeoutMs: environment.MODL_TEST_BOOT_TIMEOUT_MS,
    botJoinTimeoutMs: environment.MODL_TEST_BOT_JOIN_TIMEOUT_MS,
    artifactSeedDir: environment.MODL_TEST_ARTIFACT_SEED_DIR,
    pluginJarOverride: environment.MODL_TEST_PLUGIN_JAR,
    serverJarOverride: environment.MODL_TEST_SERVER_JAR,
    embeddedArchiveOverride: environment.MODL_TEST_EMBEDDED_ARCHIVE,
    userAgent: `modl-testing-harness/${HARNESS_VERSION}`,
    logLevel: environment.MODL_TEST_LOG_LEVEL,
  };
}

function envFileValues(): EnvironmentValues {
  const envFile = join(HARNESS_ROOT, ".env");
  if (!existsSync(envFile)) return {};
  const content = readFileSync(envFile, "utf8");
  checkEnvFile(content);
  return parseEnv(content);
}

let loaded: HarnessSettings | null = null;

export function settings(): HarnessSettings {
  loaded ??= parseSettings({ ...envFileValues(), ...process.env });
  return loaded;
}

export function hostUser(): string {
  const uid = process.getuid?.() ?? 1000;
  const gid = process.getgid?.() ?? 1000;
  return `${uid}:${gid}`;
}
