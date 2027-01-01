import assert from "node:assert/strict";
import test from "node:test";
import { areasOf, planGates, verifyMode, type GatePlan } from "./gates";
import { runSchedule, scheduledGates, type VerifyMode } from "./schedule";

const PANEL_FILE = "panel/client/src/app/App.tsx";
const BACKEND_FILE = "backend/src/main/java/gg/modl/backend/BackendApplication.java";
const MIGRATION = "backend/src/main/resources/db/migration/sqlite/V1__baseline.sql";
const MINECRAFT_FILE = "minecraft/core/build.gradle.kts";
const LIBRARY_FILE = "libs/address-scope/build.gradle.kts";
const PROTO_FILE = "proto/buf.yaml";
const WIKI_FILE = "wiki/Home.md";
const LOCK_FILE = "package-lock.json";
const SHIMS = ":verifyCompatibilityShims";
const PREBUILT = "-Pmodl.panelPrebuilt=true";
const WITHOUT_PANEL = "-Pmodl.skipPanel=true";
const HARNESS_CHECKS = ["harness types", "harness lint (cached)", "harness tests"];

function plan(mode: VerifyMode, ...files: string[]): GatePlan {
  return planGates(areasOf(files), mode);
}

function names({ schedule }: GatePlan): string[] {
  return scheduledGates(schedule).map((gate) => gate.name);
}

function gradleArgs(...files: string[]): readonly string[] {
  return plan("full", ...files).schedule.java?.args ?? [];
}

await test("one Gradle call holds every Java gate of the changed areas", () => {
  assert.deepEqual(gradleArgs(BACKEND_FILE), [":backend:build", SHIMS, "--continue", WITHOUT_PANEL]);
  assert.deepEqual(gradleArgs(MINECRAFT_FILE), ["-p", "minecraft", "build", SHIMS, "--continue"]);
  assert.deepEqual(gradleArgs(BACKEND_FILE, MINECRAFT_FILE), ["-p", "minecraft", "build", ":backend:build", SHIMS, "--continue"]);
  assert.deepEqual(gradleArgs(LIBRARY_FILE), ["build", ":backend:build", SHIMS, "--continue"]);
  assert.deepEqual(gradleArgs("build-logic/build.gradle.kts"), ["build", SHIMS, "--continue"]);
  assert.deepEqual(gradleArgs(PROTO_FILE), ["-p", "minecraft", "build", ":proto:build", ":proto:proto-panel:build", ":backend:build", SHIMS, "--continue", PREBUILT]);
  assert.deepEqual(gradleArgs(PANEL_FILE), [":dist", "--continue", PREBUILT]);
});

await test("a change across the repository keeps every gate, and the Gradle gate names its areas", () => {
  assert.deepEqual(names(plan("e2e", PANEL_FILE, BACKEND_FILE, MINECRAFT_FILE, LIBRARY_FILE, PROTO_FILE, LOCK_FILE, "Dockerfile")), [
    "panel packages", "proto lint", "panel check", "harness check", "panel build",
    "Java (proto build, backend build, minecraft build, libs/address-scope build, compatibility shims, release artifacts)",
    "image build", "image smoke", "screenshots", "quick scenario matrix",
  ]);
});

await test("a changed package-lock.json is installed before any other gate starts", async () => {
  const started: string[] = [];
  const { schedule } = plan("full", LOCK_FILE);
  assert.deepEqual(schedule.install?.args, [":backend:installPanelDependencies"]);
  const run = await runSchedule(schedule, async (gate) => {
    started.push(gate.name);
    return Promise.resolve({ gate: gate.name, ok: false, seconds: 0, failedTasks: [] });
  });
  assert.deepEqual(started, ["panel packages"]);
  assert.deepEqual(run.notRun, ["panel check", "harness check", "panel build"]);
});

await test("the packages are installed first whenever Gradle could install them beside a check", () => {
  assert.notEqual(plan("full", MINECRAFT_FILE, WIKI_FILE).schedule.install, null);
  assert.notEqual(plan("e2e", BACKEND_FILE, WIKI_FILE).schedule.install, null);
  assert.notEqual(plan("full", "build-logic/build.gradle.kts").schedule.install, null);
  for (const files of [[BACKEND_FILE, WIKI_FILE], [PANEL_FILE]]) assert.equal(plan("full", ...files).schedule.install, null);
});

await test("the quick mode runs every backend test for a changed migration and names the full gates it leaves out", () => {
  const migration = plan("quick", MIGRATION);
  assert.deepEqual(migration.schedule.java?.args, [":backend:test", SHIMS, "--continue", WITHOUT_PANEL]);
  assert.deepEqual(migration.leftOut, ["harness check", "backend build"]);
  const panel = plan("quick", PANEL_FILE);
  assert.deepEqual(names(panel), ["panel types", "panel lint (cached)", "panel tests", ...HARNESS_CHECKS]);
  assert.deepEqual(panel.leftOut, ["panel check", "harness check", "panel build", "release artifacts", "screenshots"]);
  const image = plan("quick", "docker-compose.build.yml");
  assert.deepEqual(names(image), HARNESS_CHECKS);
  assert.deepEqual(image.leftOut, ["harness check", "image build and smoke"]);
});

await test("a file whose build only CI runs still needs a check by hand, although the harness check runs", () => {
  const ciOnly = ["dev/server.sh", ".github/workflows/release.yml", ".github/workflows/build.yml", ".github/actions/setup-jdks/action.yml"];
  assert.deepEqual(areasOf([...ciOnly, BACKEND_FILE, PANEL_FILE, "testing/src/cli.ts", ".github/areas.txt", "README.md"]).unmapped, ciOnly);
  assert.deepEqual(names(plan("full", "dev/server.sh")), ["harness check"]);
});

await test("a release file runs the full Java build and the image build", () => {
  assert.deepEqual(gradleArgs("releases/3.0.0.properties"), gradleArgs("build-logic/build.gradle.kts"));
  assert.ok(names(plan("full", "releases/3.0.0.properties")).includes("image build"));
});

await test("a wiki edit runs the panel and harness checks, because both read the wiki", () => {
  assert.deepEqual(names(plan("full", WIKI_FILE)), ["panel check", "harness check"]);
  assert.deepEqual(plan("quick", WIKI_FILE).leftOut, ["panel check", "harness check"]);
  assert.deepEqual(areasOf([WIKI_FILE]).unmapped, []);
});

await test("documentation leaves nothing to run in any mode", () => {
  for (const mode of ["full", "e2e", "quick"] as const) {
    assert.deepEqual(names(plan(mode, "README.md")), []);
    assert.deepEqual(plan(mode, "README.md").leftOut, []);
  }
});

await test("the quick mode and the end-to-end run exclude each other", () => {
  assert.throws(() => verifyMode(["--quick", "--e2e"]), /pass only one/);
  assert.equal(verifyMode(["--quick"]), "quick");
  assert.equal(verifyMode(["--e2e"]), "e2e");
  assert.equal(verifyMode([]), "full");
});
