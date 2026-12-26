import { join } from "node:path";
import { fileAreas, readAreaTable, type Area } from "../lib/areas";
import { HARNESS_ROOT, REPO_ROOT } from "../lib/paths";
import type { Gate, Schedule, VerifyMode } from "./schedule";

export interface Areas {
  panel: boolean;
  wiki: boolean;
  panelSource: boolean;
  panelPackages: boolean;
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

const LIB_PATH = /^libs\/([^/]+)\//;
const PANEL_MANIFEST = /^(?:panel\/)?package(?:-lock)?\.json$/;

type LocalArea = Exclude<Area, "sql" | "java" | "all" | "compatibility-shims">;

const LOCAL_AREAS: Readonly<Record<LocalArea, (areas: Areas, file: string) => void>> = {
  wiki: (areas) => { areas.wiki = true; },
  panel: (areas) => { areas.panel = true; },
  "panel-source": (areas) => { areas.panelSource = true; },
  harness: (areas) => { areas.harness = true; },
  "build-logic": (areas) => { areas.buildLogic = true; },
  backend: (areas) => { areas.backend = true; },
  minecraft: (areas) => { areas.minecraft = true; },
  lib: (areas, file) => { areas.libs.add(LIB_PATH.exec(file)?.[1] ?? ""); },
  proto: (areas) => { areas.proto = true; },
  image: (areas) => { areas.image = true; },
};

function isLocalArea(area: Area): area is LocalArea {
  return area in LOCAL_AREAS;
}

export function areasOf(files: readonly string[]): Areas {
  const areas: Areas = { panel: false, wiki: false, panelSource: false, panelPackages: false, backend: false, minecraft: false, libs: new Set(), buildLogic: false, proto: false, harness: false, image: false, runtime: false, compatibilityShims: false, unmapped: [] };
  const table = readAreaTable(REPO_ROOT);
  for (const file of files) {
    const selected = fileAreas(file, table, REPO_ROOT);
    if (selected.mentions.includes("compatibility-shims")) areas.compatibilityShims = true;
    const local = selected.paths.filter(isLocalArea);
    for (const area of local) LOCAL_AREAS[area](areas, file);
    const onlyBuiltInCi = selected.paths.includes("java") && local.every((area) => area === "harness");
    if (onlyBuiltInCi || (local.length === 0 && selected.paths.length > 0)) areas.unmapped.push(file);
  }
  areas.panelPackages = files.some((file) => PANEL_MANIFEST.test(file));
  areas.runtime = areas.backend || areas.minecraft || areas.libs.size > 0 || areas.proto || areas.buildLogic;
  return areas;
}

interface JavaWork {
  directories: readonly string[];
  tasks: readonly string[];
}

interface Work {
  checks?: readonly Gate[];
  panelBuild?: Gate;
  java?: JavaWork;
  docker?: readonly Gate[];
}

interface Row {
  name: string;
  selected: boolean;
  full: Work;
  quick: Work | "same" | null;
}

const CHECK_IMAGE = "modl-selfhost:check";
const PROTO_ROOT = join(REPO_ROOT, "proto");
const WHOLE_REPOSITORY = ".";
const MINECRAFT = "minecraft";
const RELEASE_ARTIFACTS = ":dist";

function npm(name: string, cwd: string, ...args: string[]): Gate {
  return { name, command: "npm", args, cwd };
}

function gradle(name: string, ...args: string[]): Gate {
  return { name, command: "./gradlew", args, cwd: REPO_ROOT };
}

function quickChecks(project: string, cwd: string): Work {
  return {
    checks: [
      npm(`${project} types`, cwd, "run", "typecheck"),
      npm(`${project} lint (cached)`, cwd, "run", "lint:fast"),
      npm(`${project} tests`, cwd, "run", "test"),
    ],
  };
}

function tasks(...paths: string[]): Work {
  return { java: { directories: [], tasks: paths } };
}

function directories(...paths: string[]): Work {
  return { java: { directories: paths, tasks: [] } };
}

function gateTable(areas: Areas, e2e: boolean): Row[] {
  const libs = [...areas.libs].sort().map((lib) => `libs/${lib}`);
  const panel = areas.panel || areas.proto;
  const everyJavaConsumer = areas.proto || libs.length > 0;
  const scenarios = e2e && (areas.runtime || areas.panel);
  const image: Gate[] = [
    { name: "image build", command: "docker", args: ["build", "-t", CHECK_IMAGE, "."], cwd: REPO_ROOT },
    { name: "image smoke", command: join(REPO_ROOT, ".github/scripts/image-smoke.sh"), args: [], cwd: REPO_ROOT, env: { IMAGE: CHECK_IMAGE } },
  ];
  return [
    { name: "proto lint", selected: areas.proto, full: { checks: [npm("proto lint", PROTO_ROOT, "run", "lint")] }, quick: "same" },
    { name: "panel check", selected: panel || areas.wiki, full: { checks: [npm("panel check", REPO_ROOT, "run", "check")] }, quick: quickChecks("panel", join(REPO_ROOT, "panel")) },
    { name: "harness check", selected: areas.harness || areas.proto || areas.wiki, full: { checks: [npm("harness check", HARNESS_ROOT, "run", "check")] }, quick: quickChecks("harness", HARNESS_ROOT) },
    { name: "panel build", selected: panel, full: { panelBuild: npm("panel build", REPO_ROOT, "run", "build") }, quick: null },
    { name: "full Java build", selected: areas.buildLogic, full: directories(WHOLE_REPOSITORY), quick: { java: { directories: [WHOLE_REPOSITORY], tasks: [":check"] } } },
    { name: "proto build", selected: areas.proto, full: tasks(":proto:build", ":proto:proto-panel:build"), quick: tasks(":proto:test", ":proto:proto-panel:test") },
    { name: "backend build", selected: areas.backend || everyJavaConsumer, full: tasks(":backend:build"), quick: tasks(":backend:test") },
    { name: "minecraft build", selected: areas.minecraft || everyJavaConsumer, full: directories(MINECRAFT), quick: directories(MINECRAFT) },
    { name: `${libs.join(", ")} build`, selected: libs.length > 0, full: directories(...libs), quick: directories(...libs) },
    { name: "compatibility shims", selected: areas.compatibilityShims || areas.runtime, full: tasks(":verifyCompatibilityShims"), quick: "same" },
    { name: "release artifacts", selected: areas.panelSource || scenarios, full: tasks(RELEASE_ARTIFACTS), quick: null },
    { name: "image build and smoke", selected: areas.image, full: { docker: image }, quick: null },
    { name: "screenshots", selected: areas.panelSource, full: { docker: [npm("screenshots", HARNESS_ROOT, "run", "shots")] }, quick: null },
    { name: "quick scenario matrix", selected: scenarios, full: { docker: [npm("quick scenario matrix", HARNESS_ROOT, "run", "cli", "--", "matrix", "--tier", "quick")] }, quick: null },
  ];
}

interface PlannedWork {
  name: string;
  work: Work;
}

function plannedWork(row: Row, quick: boolean): PlannedWork[] {
  const work = quick && row.quick !== "same" ? row.quick : row.full;
  return work === null ? [] : [{ name: row.name, work }];
}

interface JavaCall {
  gate: Gate;
  buildsPanel: boolean;
}

function scopeArguments(scopes: readonly string[], lifecycle: string): string[] {
  const [scope] = scopes;
  if (scope === undefined) return [];
  return scopes.length > 1 || scope === WHOLE_REPOSITORY ? [lifecycle] : ["-p", scope, lifecycle];
}

function javaCall(planned: readonly PlannedWork[], quick: boolean, panelBuilt: boolean): JavaCall | null {
  const java = planned.flatMap(({ name, work }) => (work.java === undefined ? [] : [{ name, ...work.java }]));
  if (java.length === 0) return null;
  const scopes = [...new Set(java.flatMap((work) => work.directories))];
  const paths = [...new Set(java.flatMap((work) => work.tasks))];
  const packsPanel = !quick && (scopes.length > 0 || paths.includes(RELEASE_ARTIFACTS));
  const flags = ["--continue"];
  if (!packsPanel) flags.push("-Pmodl.skipPanel=true");
  else if (panelBuilt) flags.push("-Pmodl.panelPrebuilt=true");
  return {
    gate: gradle(`Java (${java.map((work) => work.name).join(", ")})`, ...scopeArguments(scopes, quick ? "test" : "build"), ...paths, ...flags),
    buildsPanel: packsPanel && !panelBuilt,
  };
}

export function verifyMode(args: readonly string[]): VerifyMode {
  const quick = args.includes("--quick");
  if (quick && args.includes("--e2e")) throw new Error("--quick skips the slow gates and --e2e adds the slowest; pass only one of them");
  if (quick) return "quick";
  return args.includes("--e2e") ? "e2e" : "full";
}

export interface GatePlan {
  schedule: Schedule;
  leftOut: string[];
}

export function planGates(areas: Areas, mode: VerifyMode): GatePlan {
  const quick = mode === "quick";
  const rows = gateTable(areas, mode === "e2e").filter((row) => row.selected);
  const planned = rows.flatMap((row) => plannedWork(row, quick));
  const checks = planned.flatMap(({ work }) => work.checks ?? []);
  const panelBuild = planned.map(({ work }) => work.panelBuild).find((gate) => gate !== undefined) ?? null;
  const java = javaCall(planned, quick, panelBuild !== null);
  const installsFirst = checks.length > 0 && (areas.panelPackages || java?.buildsPanel === true);
  return {
    schedule: {
      install: installsFirst ? gradle("panel packages", ":backend:installPanelDependencies") : null,
      checks,
      panelBuild,
      java: java?.gate ?? null,
      docker: planned.flatMap(({ work }) => work.docker ?? []),
    },
    leftOut: quick ? rows.filter((row) => row.quick !== "same").map((row) => row.name) : [],
  };
}
