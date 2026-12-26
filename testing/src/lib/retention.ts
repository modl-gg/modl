import { existsSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { removePath } from "./util";

export const REPORT_RETENTION_MS = 14 * 24 * 60 * 60 * 1000;

export function removeOlderThan(directory: string, maxAgeMs: number, now = Date.now()): void {
  if (!existsSync(directory)) return;
  for (const name of readdirSync(directory)) {
    const path = join(directory, name);
    const stats = statSync(path, { throwIfNoEntry: false });
    if (stats !== undefined && now - stats.mtimeMs > maxAgeMs) removePath(path);
  }
}
