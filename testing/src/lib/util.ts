import { createHash, randomBytes } from "node:crypto";
import { copyFileSync, createReadStream, existsSync, mkdirSync, readdirSync, readFileSync, renameSync, rmSync, statSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { pipeline } from "node:stream/promises";
import { z } from "zod";
import { cancellableDelay } from "./cancellation";

export type Awaitable<T> = T | Promise<T>;

export async function sleep(ms: number): Promise<void> {
  return cancellableDelay(ms);
}

const LEGACY_FORMATTING = /§[0-9a-fk-orx]/gi;
const ESCAPE = String.fromCharCode(0x1b);
const ANSI_ESCAPE = new RegExp(`${ESCAPE}\\[[0-9;?]*[A-Za-z]`, "g");

export function plainText(value: string): string {
  return value.replace(ANSI_ESCAPE, "").replace(LEGACY_FORMATTING, "");
}

const SECTION_SIGN = "§";

export function carriesSectionSign(value: string): boolean {
  return value.includes(SECTION_SIGN);
}

export function readJson<T>(file: string, schema: z.ZodType<T>, fallback: T): T {
  if (!existsSync(file)) return fallback;
  try {
    const parsed = schema.safeParse(JSON.parse(readFileSync(file, "utf8")));
    return parsed.success ? parsed.data : fallback;
  } catch {
    return fallback;
  }
}

export function readExistingJson<T>(file: string, schema: z.ZodType<T>): T {
  try {
    return schema.parse(JSON.parse(readFileSync(file, "utf8")));
  } catch (error) {
    throw new Error(`${file} cannot be read: ${error instanceof z.ZodError ? z.prettifyError(error) : errorMessage(error)}`, { cause: error });
  }
}

export function errnoCode(error: unknown): string | undefined {
  return error instanceof Error && "code" in error && typeof error.code === "string" ? error.code : undefined;
}

type ProcessProbe = "ours" | "another-user" | "gone";

function probeProcess(pid: number): ProcessProbe {
  try {
    process.kill(pid, 0);
    return "ours";
  } catch (error) {
    return errnoCode(error) === "EPERM" ? "another-user" : "gone";
  }
}

export function processExists(pid: number): boolean {
  return probeProcess(pid) !== "gone";
}

export function ownProcessAlive(pid: number): boolean {
  return probeProcess(pid) === "ours";
}

export function readTextFile(file: string): string | null {
  try {
    return readFileSync(file, "utf8");
  } catch (error) {
    if (errnoCode(error) === "ENOENT") return null;
    throw error;
  }
}

export function writeJson(file: string, data: unknown): void {
  mkdirSync(dirname(file), { recursive: true });
  const temporary = `${file}.${process.pid}.tmp`;
  writeFileSync(temporary, `${JSON.stringify(data, null, 2)}\n`, { mode: 0o600 });
  renameSync(temporary, file);
}

export function writeText(file: string, content: string): void {
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, content);
}

export function stageAndRename(target: string, write: (staged: string) => void): void {
  const staged = `${target}.${randomSecret(6)}.tmp`;
  try {
    write(staged);
    renameSync(staged, target);
  } catch (error) {
    rmSync(staged, { force: true });
    throw error;
  }
}

export function replaceFile(source: string, target: string): void {
  stageAndRename(target, (staged) => {
    copyFileSync(source, staged);
  });
}

export function removePath(path: string): void {
  rmSync(path, { recursive: true, force: true });
}

export function filesBelow(directory: string): string[] {
  return readdirSync(directory, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile())
    .map((entry) => join(entry.parentPath, entry.name))
    .sort();
}

export function newestModification(path: string, counts: (file: string) => boolean = () => true): number {
  const stats = statSync(path);
  if (!stats.isDirectory()) return stats.mtimeMs;
  return filesBelow(path)
    .filter(counts)
    .reduce((newest, file) => Math.max(newest, statSync(file).mtimeMs), 0);
}

export async function sha256OfFile(file: string): Promise<string> {
  const hash = createHash("sha256");
  await pipeline(createReadStream(file), hash);
  return hash.digest("hex");
}

export function sourceDigest(files: readonly string[]): string {
  const digest = createHash("sha256");
  for (const file of files) digest.update(`${file}\0${createHash("sha256").update(readFileSync(file)).digest("hex")}\n`);
  return digest.digest("hex");
}

export function randomSecret(bytes = 24): string {
  return randomBytes(bytes).toString("hex");
}

export function uuidText(bytes: Buffer): string {
  const hex = bytes.toString("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20, 32)}`;
}

export function nameUuid(name: string): string {
  const digest = createHash("md5").update(name, "utf8").digest();
  digest.writeUInt8((digest.readUInt8(6) & 0x0f) | 0x30, 6);
  digest.writeUInt8((digest.readUInt8(8) & 0x3f) | 0x80, 8);
  return uuidText(digest);
}

export function offlineUuid(username: string): string {
  return nameUuid(`OfflinePlayer:${username}`);
}

export function normalizeUuid(uuid: string): string {
  return uuid.replace(/-/g, "").toLowerCase();
}

let nameCounter = 0;

export function uniquePlayerName(prefix: string): string {
  nameCounter += 1;
  const name = `${prefix}${Date.now().toString(36).slice(-5)}${nameCounter.toString(36)}`;
  if (name.length > 16) throw new Error(`player name ${name} exceeds 16 characters; shorten the prefix "${prefix}"`);
  return name;
}

export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}

export function errorDetail(error: unknown): string {
  return error instanceof Error ? (error.stack ?? error.message) : String(error);
}

export function truncate(value: string, max = 600): string {
  return value.length > max ? `${value.slice(0, max)}...` : value;
}

export function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}
