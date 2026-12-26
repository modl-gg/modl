import { execFileSync } from "node:child_process";

const LARGEST_OUTPUT_BYTES = 512 * 1024 * 1024;
const TIMEOUT_MS = 60_000;

export function gitBytes(directory: string, args: readonly string[]): Buffer {
  return execFileSync("git", ["-c", "core.quotePath=false", ...args], { cwd: directory, maxBuffer: LARGEST_OUTPUT_BYTES, timeout: TIMEOUT_MS });
}

export function gitPaths(directory: string, args: readonly string[]): string[] {
  return gitBytes(directory, [...args, "-z"]).toString("utf8").split("\0").filter((entry) => entry !== "");
}

export function trackedAndNewFiles(directory: string): string[] {
  return gitPaths(directory, ["ls-files", "--cached", "--others", "--exclude-standard"]);
}
