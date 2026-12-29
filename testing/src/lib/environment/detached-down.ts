import { spawn } from "node:child_process";
import { closeSync, mkdirSync, openSync } from "node:fs";
import { dirname } from "node:path";
import { HARNESS_ROOT } from "../paths";

export function spawnDetachedDown(logFile: string): void {
  mkdirSync(dirname(logFile), { recursive: true });
  const log = openSync(logFile, "a");
  try {
    spawn(process.execPath, ["--import", "tsx", "src/cli.ts", "down"], { cwd: HARNESS_ROOT, detached: true, stdio: ["ignore", log, log] }).unref();
  } finally {
    closeSync(log);
  }
}
