import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { chmodSync, existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import test from "node:test";
import { parse } from "yaml";
import { z } from "zod";
import { MOD_LOADERS } from "../lib/server/mod-targets";
import { REPO_ROOT } from "../lib/paths";

const SCRIPTS = join(REPO_ROOT, ".github", "scripts");
const CHANGES = "changes";
const RESULT = "build-result";
const DIST_ARTIFACT = "modl-dist";
const UPLOAD_ACTION = "actions/upload-artifact@";
const SAVE_CACHE_ACTION = "actions/cache/save@";
const GRADLE_DOWNLOADS = "${{ steps.gradle.outputs.paths }}";
const STOP_GRADLE = "./gradlew --stop";
const CHECKOUT_ACTION = "actions/checkout@";
const HISTORY_CHECKS = ["released-migrations.sh", "frozen-surfaces.sh", "proto-breaking.sh"];

const workflowSchema = z.object({
  jobs: z.record(z.string(), z.object({
    needs: z.union([z.string().transform((job) => [job]), z.array(z.string())]).default([]),
    if: z.string().default(""),
    "continue-on-error": z.boolean().default(false),
    steps: z.array(z.object({
      if: z.string().default(""),
      uses: z.string().default(""),
      with: z.record(z.string(), z.unknown()).default({}),
      env: z.record(z.string(), z.unknown()).default({}),
      run: z.string().default(""),
    })),
  })),
});

const jobsOutput = z.array(z.string());
const loadersOutput = z.array(z.string());
const databasesOutput = z.array(z.object({ name: z.string(), suffix: z.string() }));

const JOBS = new Map(Object.entries(workflowSchema.parse(parse(readFileSync(join(REPO_ROOT, ".github", "workflows", "build.yml"), "utf8"))).jobs));

const AREA_OUTPUTS = ["JAVA", "PANEL", "SQL", "IMAGE", "HARNESS", "WIKI", "PROTO"] as const;
type AreaOutput = (typeof AREA_OUTPUTS)[number];

interface BuildKind {
  pullRequest: boolean;
  imageCheck: boolean;
  tested: boolean;
}

const PULL_REQUEST: BuildKind = { pullRequest: true, imageCheck: true, tested: false };
const PUSH: BuildKind = { pullRequest: false, imageCheck: true, tested: false };
const RELEASE: BuildKind = { pullRequest: false, imageCheck: false, tested: false };
const TESTED_RELEASE: BuildKind = { ...RELEASE, tested: true };

const JAVA_JOBS = ["java", "backend-tests", "mods"];
const DIST_JOBS = ["dist", "scenarios", "panel-e2e"];

const SELECTIONS: readonly (readonly [readonly AreaOutput[], BuildKind, readonly string[]])[] = [
  [[], PUSH, []],
  [["JAVA"], PULL_REQUEST, JAVA_JOBS],
  [["JAVA"], PUSH, [...JAVA_JOBS, "release-selftest", "fabric-loader", ...DIST_JOBS]],
  [["PANEL"], PULL_REQUEST, ["panel"]],
  [["PANEL"], PUSH, ["panel", ...DIST_JOBS]],
  [["SQL"], PULL_REQUEST, []],
  [["SQL"], PUSH, ["dialects"]],
  [["IMAGE"], PULL_REQUEST, ["docker"]],
  [["IMAGE"], PUSH, ["docker"]],
  [["IMAGE"], RELEASE, []],
  [["HARNESS"], PULL_REQUEST, ["harness"]],
  [["HARNESS"], PUSH, ["harness", "fabric-loader", ...DIST_JOBS]],
  [["PROTO"], PULL_REQUEST, ["proto"]],
  [["PROTO"], PUSH, ["proto"]],
  [["WIKI"], PULL_REQUEST, ["panel", "harness"]],
  [["WIKI"], PUSH, ["panel", "harness"]],
  [AREA_OUTPUTS, TESTED_RELEASE, ["dist"]],
];

interface ScriptResult {
  status: number | null;
  output: string;
}

function runScript(name: string, env: Readonly<Record<string, string>>, args: readonly string[] = []): ScriptResult {
  const result = spawnSync("bash", [join(SCRIPTS, name), ...args], { cwd: REPO_ROOT, encoding: "utf8", env: { PATH: process.env["PATH"] ?? "", ...env } });
  return { status: result.status, output: `${result.stdout}${result.stderr}` };
}

function outputOf(result: ScriptResult, key: string): unknown {
  assert.equal(result.status, 0, result.output);
  const line = result.output.split("\n").find((candidate) => candidate.startsWith(`${key}=`));
  assert.ok(line !== undefined, `no ${key} in ${result.output}`);
  return JSON.parse(line.slice(key.length + 1));
}

function selectedJobs(areas: readonly AreaOutput[], kind: BuildKind): string[] {
  const outputs = Object.fromEntries(AREA_OUTPUTS.map((area) => [area, String(areas.includes(area))]));
  const result = runScript("selected-jobs.sh", { ...outputs, PULL_REQUEST: String(kind.pullRequest), IMAGE_CHECK: String(kind.imageCheck), TESTED: String(kind.tested) });
  return jobsOutput.parse(outputOf(result, "jobs")).sort();
}

function jobNamed(name: string): z.infer<typeof workflowSchema>["jobs"][string] {
  const job = JOBS.get(name);
  assert.ok(job !== undefined, `build.yml has no job ${name}`);
  return job;
}

const selectableJobs = [...JOBS.keys()].filter((job) => job !== CHANGES && job !== RESULT);
const jobsThatNeverBlock = selectableJobs.filter((job) => jobNamed(job)["continue-on-error"]);

await test("the changed areas and the kind of build select these jobs", () => {
  for (const [areas, kind, expected] of SELECTIONS) {
    assert.deepEqual(selectedJobs(areas, kind), [...expected].sort(), `${areas.join(", ")} with ${JSON.stringify(kind)}`);
  }
});

await test("all areas together select every job of build.yml, and no job is selected without the jobs it needs", () => {
  assert.deepEqual(selectedJobs(AREA_OUTPUTS, PUSH), [...selectableJobs].sort());
  for (const [areas, kind] of SELECTIONS) {
    const selected = selectedJobs(areas, kind);
    for (const job of selected) {
      const missing = jobNamed(job).needs.filter((needed) => needed !== CHANGES && !selected.includes(needed));
      assert.deepEqual(missing, [], `${job} needs jobs that ${areas.join(", ")} with ${JSON.stringify(kind)} does not select`);
    }
  }
});

function jobsOnMain(file: string): string[] {
  const changed = runScript("changed-areas.sh", {}, ["--files", file]);
  assert.equal(changed.status, 0, changed.output);
  const selection = changed.output.trimEnd().split("\n").at(-1) ?? "";
  const areas = selection.split(" ").filter((entry) => entry.endsWith("=true")).map((entry) => entry.slice(0, entry.indexOf("=")).toUpperCase());
  return selectedJobs(AREA_OUTPUTS.filter((area) => areas.includes(area)), PUSH);
}

await test("a wiki edit on main runs the panel and harness checks and nothing else", () => {
  assert.deepEqual(jobsOnMain("wiki/Home.md"), ["harness", "panel"]);
});

await test("a commit that adds a release file runs every job on main", () => {
  assert.deepEqual(jobsOnMain("releases/3.0.0.properties"), [...selectableJobs].sort());
});

interface MainBuild {
  event: string;
  jobs: Readonly<Record<string, string>>;
}

function testedOnMain(builds: readonly MainBuild[], unreadable = "none"): unknown {
  const directory = mkdtempSync(join(tmpdir(), "modl-tested-"));
  try {
    const runs = builds.map(({ event }, id) => ({ id, event }));
    writeFileSync(join(directory, "runs.json"), JSON.stringify({ workflow_runs: runs }));
    builds.forEach(({ jobs }, id) => {
      writeFileSync(join(directory, `jobs-${String(id)}.json`), JSON.stringify({ jobs: Object.entries(jobs).map(([name, conclusion]) => ({ name, conclusion })) }));
    });
    const gh = join(directory, "gh");
    writeFileSync(gh, `#!/usr/bin/env bash
set -euo pipefail
for argument in "$@"; do
  case "$argument" in
    */workflows/build.yml/runs\\?head_sha=abc\\&branch=main\\&status=success*) file=runs.json ;;
    */actions/runs/*/jobs*) id="\${argument#*/actions/runs/}"; file="jobs-\${id%%/*}.json" ;;
  esac
  filter="$argument"
done
[ "$file" != "${unreadable}" ] || exit 1
jq -r "$filter" "${directory}/$file"
`);
    chmodSync(gh, 0o755);
    return outputOf(runScript("tested-on-main.sh", { PATH: `${directory}:${process.env["PATH"] ?? ""}`, COMMIT: "abc", GH_REPO: "modl-gg/modl" }), "tested");
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
}

await test("a release skips its checks only when one build on main ran all of them on that commit", () => {
  const full = { java: "success", panel: "success", optional: "failure" };
  const partial = { java: "skipped", panel: "success" };
  assert.equal(testedOnMain([{ event: "push", jobs: full }]), true);
  assert.equal(testedOnMain([{ event: "push", jobs: partial }, { event: "workflow_dispatch", jobs: full }]), true);
  assert.equal(testedOnMain([{ event: "push", jobs: partial }]), false);
  assert.equal(testedOnMain([{ event: "pull_request", jobs: full }]), false);
  assert.equal(testedOnMain([]), false);
  assert.equal(testedOnMain([{ event: "push", jobs: full }], "runs.json"), false);
  assert.equal(testedOnMain([{ event: "push", jobs: full }], "jobs-0.json"), false);
});

await test("every check against an earlier release runs in a job that checks out the whole history", () => {
  for (const script of HISTORY_CHECKS) {
    const jobs = [...JOBS].filter(([, job]) => job.steps.some((step) => step.run.includes(`.github/scripts/${script}`)));
    assert.ok(jobs.length > 0, `no job of build.yml runs ${script}`);
    for (const [name, job] of jobs) {
      const checkout = job.steps.find((step) => step.uses.startsWith(CHECKOUT_ACTION));
      assert.equal(checkout?.with["fetch-depth"], 0, `${name} runs ${script}`);
    }
  }
});

await test("a missing area output stops the selection", () => {
  assert.equal(runScript("selected-jobs.sh", { JAVA: "true" }).status, 1);
});

await test("every job of build.yml runs exactly when it is selected", () => {
  for (const job of selectableJobs) {
    assert.equal(jobNamed(job).if, `\${{ contains(fromJSON(needs.${CHANGES}.outputs.jobs), '${job}') }}`, job);
    assert.ok(jobNamed(job).needs.includes(CHANGES), `${job} does not need ${CHANGES}`);
  }
});

await test("no step is left out for the changed areas, so a job that passed ran all of its checks", () => {
  for (const [name, job] of JOBS) {
    for (const step of job.steps) assert.ok(!step.if.includes(`needs.${CHANGES}`), `${name} has a step with if: ${step.if}`);
  }
});

await test("build-result always runs and waits for every job that can block", () => {
  const result = jobNamed(RESULT);
  assert.equal(result.if, "${{ always() }}");
  assert.deepEqual([...result.needs].sort(), [CHANGES, ...selectableJobs.filter((job) => !jobsThatNeverBlock.includes(job))].sort());
  assert.deepEqual(result.steps.flatMap((step) => step.env["NOT_BLOCKING"] ?? []), [jobsThatNeverBlock.join(" ")]);
});

await test("only the dist job uploads the release artifacts, and never for a pull request", () => {
  const uploads = [...JOBS].filter(([, job]) => job.steps.some((step) => step.uses.startsWith(UPLOAD_ACTION) && step.with["name"] === DIST_ARTIFACT));
  assert.deepEqual(uploads.map(([name]) => name), ["dist"]);
  assert.ok(!selectedJobs(AREA_OUTPUTS, PULL_REQUEST).includes("dist"));
});

function buildResult(selected: readonly string[] | null, results: Readonly<Record<string, string>>): ScriptResult {
  const needs = Object.fromEntries(Object.entries(results).map(([job, result]) => [job, { result, outputs: {} }]));
  return runScript("build-result.sh", { NEEDS: JSON.stringify(needs), SELECTED: selected === null ? "" : JSON.stringify(selected), NOT_BLOCKING: "optional" });
}

await test("build-result passes only when every selected job passed and nothing else failed", () => {
  const cases: readonly (readonly [readonly string[] | null, Readonly<Record<string, string>>, string | null])[] = [
    [["java"], { changes: "success", java: "success", panel: "skipped" }, null],
    [["java", "optional"], { changes: "success", java: "success" }, null],
    [[], { changes: "success", java: "skipped" }, null],
    [["java"], { changes: "success", java: "failure" }, "java ended as failure"],
    [["java"], { changes: "success", java: "cancelled" }, "java ended as cancelled"],
    [["java"], { changes: "success", java: "skipped" }, "java was skipped although the changed areas need it"],
    [[], { changes: "success", java: "failure" }, "java ended as failure"],
    [["java", "forgotten"], { changes: "success", java: "success" }, "forgotten was selected, but build-result does not wait for it"],
    [null, { changes: "success", java: "skipped" }, "changes passed without a list of the jobs it selected"],
    [null, { changes: "failure", java: "skipped" }, "changes ended as failure"],
    [null, { changes: "cancelled", java: "skipped" }, "changes ended as cancelled"],
  ];
  for (const [selected, results, problem] of cases) {
    const result = buildResult(selected, results);
    assert.equal(result.status, problem === null ? 0 : 1, result.output);
    if (problem !== null) assert.ok(result.output.includes(`::error::${problem}`), result.output);
  }
});

await test("build-result names only jobs it waited for as passed", () => {
  const result = buildResult(["java", "optional"], { changes: "success", java: "success" });
  assert.equal(result.output.trim(), "Every job the changed areas need passed: java");
});

await test("the Gradle daemon stops right before every save of the Gradle downloads", () => {
  const saves = [...JOBS.values()].flatMap(({ steps }) => steps.flatMap((step, index) => (
    step.uses.startsWith(SAVE_CACHE_ACTION) && step.with["path"] === GRADLE_DOWNLOADS ? [{ save: step, before: steps[index - 1] }] : []
  )));
  assert.ok(saves.length > 0);
  for (const { save, before } of saves) {
    assert.equal(before?.run, STOP_GRADLE);
    assert.equal(before.if, save.if);
  }
});

await test("the external test databases of the backend become one job each", () => {
  const databases = databasesOutput.parse(outputOf(runScript("test-databases.sh", {}), "databases"));
  assert.ok(databases.length > 0);
  assert.equal(new Set(databases.map((database) => database.suffix)).size, databases.length);
});

await test("every mod loader with targets becomes one job, and each job builds the shared mod module that the java job leaves out", () => {
  const loaders = loadersOutput.parse(outputOf(runScript("mod-loaders.sh", {}), "loaders"));
  assert.deepEqual([...loaders].sort(), [...MOD_LOADERS].sort());
  for (const loader of loaders) assert.ok(existsSync(join(REPO_ROOT, "minecraft", "mods", loader, "distribution", "build.gradle.kts")), loader);
  const commands = (job: string): string[] => jobNamed(job).steps.map((step) => step.run).filter((run) => run.startsWith("./gradlew") && run !== STOP_GRADLE);
  assert.deepEqual(commands("java"), ["./gradlew build dist -x :backend:test -Pmodl.skipMods=true"]);
  assert.deepEqual(commands("backend-tests"), ["./gradlew :backend:test :backend:sqliteFullSizeTest --continue -Pmodl.skipPanel=true -Pmodl.skipMods=true"]);
  assert.deepEqual(commands("mods"), [
    "./gradlew dist --dry-run -Pmodl.skipPanel=true",
    './gradlew -p "minecraft/mods/$LOADER" build :minecraft:mods:modded:outer:build -Pmodl.skipPanel=true',
  ]);
});

await test("a checkout without mod targets stops the build, and a new loader directory with targets joins the list", () => {
  const directory = mkdtempSync(join(tmpdir(), "modl-loaders-"));
  try {
    assert.equal(runScript("mod-loaders.sh", {}, [directory]).status, 1);
    const targets = join(directory, "minecraft", "mods", "quilt", "targets.json");
    mkdirSync(dirname(targets), { recursive: true });
    writeFileSync(targets, "[]");
    assert.deepEqual(outputOf(runScript("mod-loaders.sh", {}, [directory]), "loaders"), ["quilt"]);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});

await test("a list of test databases that cannot be read stops the build", () => {
  const directory = mkdtempSync(join(tmpdir(), "modl-databases-"));
  try {
    for (const [name, content] of [["empty.txt", ""], ["short.txt", "mysql-8.4 Mysql\n"]] as const) {
      const file = join(directory, name);
      writeFileSync(file, content);
      assert.equal(runScript("test-databases.sh", {}, [file]).status, 1, name);
    }
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});

await test("every screenshot backend log loses its codes, links, and tokens before it is shown or uploaded", () => {
  const directory = mkdtempSync(join(tmpdir(), "modl-logs-"));
  const secret = "482913";
  const link = "0123456789abcdefABCDEF";
  try {
    const logs = ["backend.log", "backend-setup.log", "backend-flows-2.log"].map((name) => join(directory, name));
    for (const log of logs) writeFileSync(log, `started\nLogin code for owner@modl.test: ${secret}\nOwner sign-in code: ${secret}\nopen http://127.0.0.1:18130/invite/${link}\nGET /verify?token=${secret}&page=1\n`);
    const result = runScript("redact-backend-logs.sh", {}, [directory]);
    assert.equal(result.status, 0, result.output);
    for (const text of [result.output, ...logs.map((log) => readFileSync(log, "utf8"))]) {
      assert.ok(!text.includes(secret) && !text.includes(link), text);
      assert.ok(text.includes("started") && text.includes("[redacted]"), text);
    }
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
