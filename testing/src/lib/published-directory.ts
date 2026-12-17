import { existsSync, mkdirSync, mkdtempSync, readdirSync, renameSync, rmSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { processExists, writeText } from "./util";

const PUBLISHED_MARKER = ".published";

export function isPublished(target: string): boolean {
  return existsSync(join(target, PUBLISHED_MARKER));
}

function stagingPrefix(target: string): string {
  return `.${basename(target)}.staging-`;
}

function stagingOwner(entry: string, prefix: string): number | null {
  const owner = Number(entry.slice(prefix.length).split("-")[0]);
  return Number.isInteger(owner) && owner > 0 ? owner : null;
}

function sweepAbandonedStaging(target: string): void {
  const prefix = stagingPrefix(target);
  for (const entry of readdirSync(dirname(target))) {
    if (!entry.startsWith(prefix)) continue;
    const owner = stagingOwner(entry, prefix);
    if (owner === null || !processExists(owner)) rmSync(join(dirname(target), entry), { recursive: true, force: true });
  }
}

export async function publishOnce(target: string, build: (staging: string) => Promise<void>): Promise<void> {
  if (isPublished(target)) return;
  mkdirSync(dirname(target), { recursive: true });
  sweepAbandonedStaging(target);
  const staging = mkdtempSync(join(dirname(target), `${stagingPrefix(target)}${String(process.pid)}-`));
  try {
    await build(staging);
    writeText(join(staging, PUBLISHED_MARKER), new Date().toISOString());
    try {
      renameSync(staging, target);
    } catch (error) {
      if (!isPublished(target)) throw error;
    }
  } finally {
    rmSync(staging, { recursive: true, force: true });
  }
}
