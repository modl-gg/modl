import { execFileSync, spawn } from "node:child_process";
import { createHash } from "node:crypto";
import { closeSync, existsSync, mkdirSync, openSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { createLogger } from "./lib/log";
import { HARNESS_ROOT, REPO_ROOT } from "./lib/paths";
import { removePath, writeJson } from "./lib/util";
import { areasOf, planGates, verifyMode, type Areas, type GatePlan } from "./verify/gates";
import { failedGradleTasks, passed, provesDiff, runSchedule, scheduledGates, type Gate, type GateResult, type GateRun, type VerifyMode } from "./verify/schedule";

const VERIFY_RECORD = join(HARNESS_ROOT, ".verify", "last.json");
const VERIFY_LOGS = join(HARNESS_ROOT, ".verify", "logs");
const log = createLogger("verify");

function gitBytes(args: string[]): Buffer {
  return execFileSync("git", ["-c", "core.quotePath=false", ...args], { cwd: REPO_ROOT, maxBuffer: 512 * 1024 * 1024, timeout: 60_000 });
}

function gitPaths(args: string[]): string[] {
  return gitBytes([...args, "-z"]).toString("utf8").split("\0").filter((entry) => entry !== "");
}

export function changedFiles(): string[] {
  return [...new Set([...gitPaths(["diff", "--name-only", "--no-renames", "HEAD"]), ...gitPaths(["ls-files", "--others", "--exclude-standard"])])].sort();
}

export function diffFingerprint(): string {
  const hash = createHash("sha256").update(gitBytes(["diff", "HEAD", "--binary"]));
  for (const file of gitPaths(["ls-files", "--others", "--exclude-standard"]).sort()) {
    const path = join(REPO_ROOT, file);
    hash.update(file);
    if (existsSync(path) && statSync(path).isFile()) hash.update(readFileSync(path));
  }
  return hash.digest("hex");
}

function logFile(gate: Gate): string {
  return join(VERIFY_LOGS, `${gate.name.replace(/[^a-z0-9]+/gi, "-").slice(0, 80)}.log`);
}

async function runGate(gate: Gate): Promise<GateResult> {
  const started = Date.now();
  const output = logFile(gate);
  log.info(`> ${gate.name}: ${gate.command} ${gate.args.join(" ")} (output in ${output})`);
  const descriptor = openSync(output, "w");
  const code = await new Promise<number>((resolve) => {
    const child = spawn(gate.command, gate.args, { cwd: gate.cwd, env: { ...process.env, ...gate.env }, stdio: ["ignore", descriptor, descriptor] });
    child.on("error", (error) => {
      log.error(`${gate.name}: ${error.message}`);
      resolve(1);
    });
    child.on("close", (exit) => {
      resolve(exit ?? 1);
    });
  });
  closeSync(descriptor);
  const seconds = Math.round((Date.now() - started) / 1000);
  const failure = code === 0 ? "" : readFileSync(output, "utf8");
  if (code !== 0) process.stdout.write(`\n${failure}\n`);
  log.info(`${code === 0 ? "passed" : "FAILED"}: ${gate.name} (${String(seconds)} s)`);
  return { gate: gate.name, ok: code === 0, seconds, failedTasks: failedGradleTasks(failure) };
}

function describePlan(files: readonly string[], areas: Areas, plan: GatePlan, mode: VerifyMode): void {
  const gates = scheduledGates(plan.schedule);
  if (files.length === 0) log.info("no uncommitted changes");
  else if (gates.length > 0) log.info(`${String(files.length)} changed files; gates: ${gates.map((gate) => gate.name).join(", ")}`);
  else if (areas.unmapped.length === 0 && plan.leftOut.length === 0) log.info("only documentation changed; nothing to run");
  if (areas.unmapped.length > 0) log.warn(`no gate covers: ${areas.unmapped.join(", ")}; check them by hand (verify does not record this diff as verified)`);
  if (mode === "full" && areas.runtime) log.info("plugin or backend code changed: add --e2e to rebuild dist and run the quick scenario matrix");
  if (plan.leftOut.length > 0) log.warn(`--quick leaves out these full gates: ${plan.leftOut.join(", ")}`);
  if (mode === "quick") log.warn("--quick never records the diff as verified; run npm run verify before handing back");
}

function describeRun(run: GateRun): void {
  const failed = run.results.filter((result) => !result.ok).map((result) => [result.gate, ...result.failedTasks].join(" "));
  if (failed.length > 0) log.error(`failed: ${failed.join(", ")}`);
  if (run.notRun.length > 0) log.warn(`not run after the failure: ${run.notRun.join(", ")}`);
}

async function main(): Promise<void> {
  const args = process.argv.slice(2);
  if (args.includes("--fingerprint")) {
    process.stdout.write(`${diffFingerprint()}\n`);
    return;
  }
  const mode = verifyMode(args);
  const files = changedFiles();
  const areas = areasOf(files);
  const plan = planGates(areas, mode);
  describePlan(files, areas, plan, mode);
  if (args.includes("--dry-run")) return;
  const fingerprint = diffFingerprint();
  removePath(VERIFY_LOGS);
  mkdirSync(VERIFY_LOGS, { recursive: true });
  const run = await runSchedule(plan.schedule, runGate);
  describeRun(run);
  const filesUnchanged = diffFingerprint() === fingerprint;
  if (provesDiff({ mode, run, filesUnchanged, unmapped: areas.unmapped })) {
    writeJson(VERIFY_RECORD, { fingerprint, verifiedAt: new Date().toISOString(), e2e: mode === "e2e", gates: run.results });
  }
  if (passed(run) && !filesUnchanged) log.warn("files changed while verify ran; run it again");
  process.exitCode = passed(run) ? 0 : 1;
}

await main();
