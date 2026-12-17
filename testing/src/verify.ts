import { execFileSync, spawn } from "node:child_process";
import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { createLogger } from "./lib/log";
import { MOD_LOADERS } from "./lib/mod-targets";
import { HARNESS_ROOT, REPO_ROOT } from "./lib/paths";
import { writeJson } from "./lib/util";

const VERIFY_RECORD = join(HARNESS_ROOT, ".verify", "last.json");
const log = createLogger("verify");

interface Gate {
  name: string;
  command: string;
  args: string[];
  cwd: string;
  env?: Readonly<Record<string, string>>;
}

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

const DOCS_ONLY_FILE = join(HARNESS_ROOT, "docs-only-paths.txt");

function globToRegExp(glob: string): RegExp {
  const escaped = glob.replace(/[.+^${}()|[\]\\]/g, "\\$&").replace(/\*/g, ".*").replace(/\?/g, ".");
  return new RegExp(`^${escaped}$`);
}

function docsOnlyMatcher(): (file: string) => boolean {
  const lines = readFileSync(DOCS_ONLY_FILE, "utf8").split("\n").map((line) => line.trim()).filter((line) => line !== "");
  const include = lines.filter((line) => !line.startsWith("!")).map(globToRegExp);
  const exclude = lines.filter((line) => line.startsWith("!")).map((line) => globToRegExp(line.slice(1)));
  return (file) => include.some((pattern) => pattern.test(file)) && !exclude.some((pattern) => pattern.test(file));
}

interface Areas {
  panel: boolean;
  wiki: boolean;
  panelSource: boolean;
  backend: boolean;
  minecraft: boolean;
  libs: Set<string>;
  buildLogic: boolean;
  proto: boolean;
  harness: boolean;
  image: boolean;
  runtime: boolean;
  compatibilityShims: boolean;
  unmapped: string[];
}

interface AreaRule {
  matches: (file: string) => boolean;
  apply: (areas: Areas, file: string) => void;
}

const ROOT_NODE_FILES: readonly string[] = ["package.json", "package-lock.json", "tsconfig.strict.json", "eslint.strict.mjs"];
const JAVA_BUILD_FILES: readonly string[] = ["build.gradle.kts", "settings.gradle.kts", "gradle.properties", "lombok.config", "gradlew", "gradlew.bat"];
const JAVA_BUILD_FOLDERS: readonly string[] = ["build-logic/", "gradle/", "releases/"];
const LEGAL_NOTICE_FILES: readonly string[] = ["LICENSE", "THIRD_PARTY_NOTICES.md"];
const MOD_TARGETS_FILES: readonly string[] = MOD_LOADERS.map((loader) => `minecraft/platforms/${loader}/targets.json`);
const MOD_TARGETS_SCHEMA_FILE = "minecraft/platforms/targets.schema.json";
const VERSION_CATALOG_FILE = "gradle/libs.versions.toml";
const REPLAY_LIMITS_FIXTURE = "libs/replay-format/src/test/resources/gg/modl/minecraft/replay/format/replay-limits.txt";
const PLATFORM_VERSION_PAGES: readonly string[] = ["wiki/Fabric.md", "wiki/Requirements.md"];
const PANEL_FACT_FILES: readonly string[] = [REPLAY_LIMITS_FIXTURE];
const HARNESS_FACT_FILES: readonly string[] = [...MOD_TARGETS_FILES, MOD_TARGETS_SCHEMA_FILE, VERSION_CATALOG_FILE, REPLAY_LIMITS_FIXTURE, ...PLATFORM_VERSION_PAGES];
const IMAGE_FILES: readonly string[] = ["Dockerfile", ".dockerignore", "docker-compose.yml", "docker-compose.build.yml", ".github/scripts/image-smoke.sh"];

function isLegalNotice(file: string): boolean {
  return LEGAL_NOTICE_FILES.includes(file) || file.startsWith("licenses/");
}
const LIB_PATH = /^libs\/([^/]+)\//;

const AREA_RULES: readonly AreaRule[] = [
  { matches: (file) => file.startsWith("wiki/"), apply: (areas) => { areas.wiki = true; } },
  { matches: (file) => file.startsWith("panel/") || ROOT_NODE_FILES.includes(file) || PANEL_FACT_FILES.includes(file), apply: (areas) => { areas.panel = true; } },
  { matches: (file) => file.startsWith("panel/client/src/"), apply: (areas) => { areas.panelSource = true; } },
  { matches: (file) => file.startsWith("testing/") || ROOT_NODE_FILES.includes(file) || HARNESS_FACT_FILES.includes(file), apply: (areas) => { areas.harness = true; } },
  { matches: (file) => JAVA_BUILD_FILES.includes(file) || JAVA_BUILD_FOLDERS.some((folder) => file.startsWith(folder)) || isLegalNotice(file), apply: (areas) => { areas.buildLogic = true; } },
  { matches: (file) => file.startsWith("backend/"), apply: (areas) => { areas.backend = true; } },
  { matches: (file) => file.startsWith("minecraft/"), apply: (areas) => { areas.minecraft = true; } },
  { matches: (file) => LIB_PATH.test(file), apply: (areas, file) => { areas.libs.add(LIB_PATH.exec(file)?.[1] ?? ""); } },
  { matches: (file) => file.startsWith("proto/"), apply: (areas) => { areas.proto = true; } },
  { matches: (file) => IMAGE_FILES.includes(file) || file.startsWith("releases/") || isLegalNotice(file), apply: (areas) => { areas.image = true; } },
];

const SHIM_LIST_SUFFIX = "-compat.txt";

function compatibilityShimNames(): string[] {
  return readdirSync(join(REPO_ROOT, "releases"))
    .filter((name) => name.endsWith(SHIM_LIST_SUFFIX))
    .map((name) => name.slice(0, -SHIM_LIST_SUFFIX.length).toLowerCase());
}

function mentionsCompatibilityShim(file: string, shims: readonly string[]): boolean {
  const path = join(REPO_ROOT, file);
  const text = existsSync(path) && statSync(path).isFile() ? readFileSync(path, "latin1").toLowerCase() : "";
  return shims.some((shim) => file.toLowerCase().includes(shim) || text.includes(shim));
}

function areasOf(files: readonly string[]): Areas {
  const areas: Areas = { panel: false, wiki: false, panelSource: false, backend: false, minecraft: false, libs: new Set(), buildLogic: false, proto: false, harness: false, image: false, runtime: false, compatibilityShims: false, unmapped: [] };
  const docsOnly = docsOnlyMatcher();
  const shims = compatibilityShimNames();
  for (const file of files) {
    if (mentionsCompatibilityShim(file, shims)) areas.compatibilityShims = true;
    if (docsOnly(file)) continue;
    const rules = AREA_RULES.filter((rule) => rule.matches(file));
    for (const rule of rules) rule.apply(areas, file);
    if (rules.length === 0) areas.unmapped.push(file);
  }
  areas.runtime = areas.backend || areas.minecraft || areas.libs.size > 0 || areas.proto || areas.buildLogic;
  return areas;
}

function gradle(name: string, ...args: string[]): Gate {
  return { name, command: "./gradlew", args, cwd: REPO_ROOT };
}

function npm(name: string, cwd: string, ...args: string[]): Gate {
  return { name, command: "npm", args, cwd };
}

function docker(name: string, ...args: string[]): Gate {
  return { name, command: "docker", args, cwd: REPO_ROOT };
}

function script(name: string, path: string, env: Readonly<Record<string, string>>): Gate {
  return { name, command: join(REPO_ROOT, path), args: [], cwd: REPO_ROOT, env };
}

const CHECK_IMAGE = "modl-selfhost:check";

function gatesFor(areas: Areas, e2e: boolean): Gate[] {
  const gates: Gate[] = [];
  if (areas.proto) gates.push(npm("proto lint", join(REPO_ROOT, "proto"), "run", "lint"));
  if (areas.panel || areas.proto) gates.push(npm("panel check", REPO_ROOT, "run", "check"), npm("panel build", REPO_ROOT, "run", "build"));
  else if (areas.wiki) gates.push(npm("panel check", REPO_ROOT, "run", "check"));
  if (areas.buildLogic) gates.push(gradle("build-logic tests", "-p", "build-logic", "test"), gradle("full Java build", "build"));
  else {
    const libs = areas.libs.size > 0;
    if (areas.backend || areas.proto || libs) gates.push(gradle("backend build", ":backend:build", "-Pmodl.skipPanel=true"));
    if (areas.minecraft || areas.proto || libs) gates.push(gradle("minecraft build", "-p", "minecraft", "build"));
    for (const lib of [...areas.libs].sort()) gates.push(gradle(`libs/${lib} build`, "-p", `libs/${lib}`, "build"));
  }
  if (!areas.buildLogic && (areas.compatibilityShims || areas.runtime)) gates.push(gradle("compatibility shims", "verifyCompatibilityShims"));
  if (areas.harness || areas.proto) gates.push(npm("harness check", HARNESS_ROOT, "run", "check"));
  if (areas.image) gates.push(docker("image build", "build", "-t", CHECK_IMAGE, "."), script("image smoke", ".github/scripts/image-smoke.sh", { IMAGE: CHECK_IMAGE }));
  const distNeeded = areas.panelSource || (e2e && (areas.runtime || areas.panel));
  if (distNeeded) gates.push(gradle("release artifacts", "dist"));
  if (areas.panelSource) gates.push(npm("screenshots", HARNESS_ROOT, "run", "shots"));
  if (e2e && (areas.runtime || areas.panel)) gates.push(npm("quick scenario matrix", HARNESS_ROOT, "run", "cli", "--", "matrix", "--tier", "quick"));
  return gates;
}

async function runGate(gate: Gate): Promise<{ ok: boolean; seconds: number }> {
  const started = Date.now();
  log.info(`> ${gate.name}: ${gate.command} ${gate.args.join(" ")}`);
  const code = await new Promise<number>((resolve) => {
    const child = spawn(gate.command, gate.args, { cwd: gate.cwd, env: { ...process.env, ...gate.env }, stdio: "inherit" });
    child.on("error", (error) => {
      log.error(`${gate.name}: ${error.message}`);
      resolve(1);
    });
    child.on("close", (exit) => {
      resolve(exit ?? 1);
    });
  });
  const seconds = Math.round((Date.now() - started) / 1000);
  log.info(`${code === 0 ? "passed" : "FAILED"}: ${gate.name} (${String(seconds)} s)`);
  return { ok: code === 0, seconds };
}

async function main(): Promise<void> {
  const args = process.argv.slice(2);
  if (args.includes("--fingerprint")) {
    process.stdout.write(`${diffFingerprint()}\n`);
    return;
  }
  const e2e = args.includes("--e2e");
  const dryRun = args.includes("--dry-run");
  const files = changedFiles();
  const areas = areasOf(files);
  const gates = gatesFor(areas, e2e);
  if (files.length === 0) log.info("no uncommitted changes");
  else if (gates.length > 0) log.info(`${String(files.length)} changed files; gates: ${gates.map((gate) => gate.name).join(", ")}`);
  else if (areas.unmapped.length === 0) log.info("only documentation changed; nothing to run");
  if (areas.unmapped.length > 0) log.warn(`no gate covers: ${areas.unmapped.join(", ")}; check them by hand (verify does not record this diff as verified)`);
  if (!e2e && areas.runtime) log.info("plugin or backend code changed: add --e2e to rebuild dist and run the quick scenario matrix");
  if (dryRun) return;
  const fingerprint = diffFingerprint();
  const results: { gate: string; ok: boolean; seconds: number }[] = [];
  for (const gate of gates) {
    const result = await runGate(gate);
    results.push({ gate: gate.name, ...result });
    if (!result.ok) break;
  }
  const ok = results.every((result) => result.ok);
  const unchanged = (diffFingerprint()) === fingerprint;
  if (ok && unchanged && areas.unmapped.length === 0) writeJson(VERIFY_RECORD, { fingerprint, verifiedAt: new Date().toISOString(), e2e, gates: results });
  if (ok && !unchanged) log.warn("files changed while verify ran; run it again");
  process.exitCode = ok ? 0 : 1;
}

await main();
