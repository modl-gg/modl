import assert from "node:assert/strict";
import test from "node:test";
import { failedGradleTasks, passed, provesDiff, runSchedule, type Gate, type GateResult, type GateRun, type Schedule, type VerifyOutcome } from "./schedule";

function gate(name: string): Gate {
  return { name, command: "true", args: [], cwd: "." };
}

function result(name: string, ok: boolean): GateResult {
  return { gate: name, ok, seconds: 1, failedTasks: [] };
}

const EVERY_LANE: Schedule = {
  install: gate("install"),
  checks: [gate("panel"), gate("harness")],
  panelBuild: gate("panel build"),
  java: gate("java"),
  docker: [gate("image"), gate("matrix")],
};

class ManualGates {
  readonly started: string[] = [];
  readonly run: Promise<GateRun>;
  private readonly endings = new Map<string, (ok: boolean) => void>();

  constructor(schedule: Schedule) {
    this.run = runSchedule(schedule, async (started) => new Promise<GateResult>((resolve) => {
      this.started.push(started.name);
      this.endings.set(started.name, (ok) => { resolve(result(started.name, ok)); });
    }));
  }

  async end(name: string, ok = true): Promise<void> {
    this.endings.get(name)?.(ok);
    await new Promise((resolve) => setImmediate(resolve));
  }
}

await test("the install runs alone, checks run beside the slow lane, and the slow lane runs in order", async () => {
  const gates = new ManualGates(EVERY_LANE);
  assert.deepEqual(gates.started, ["install"]);
  await gates.end("install");
  assert.deepEqual(gates.started.slice(1), ["panel", "harness", "panel build"]);
  await gates.end("panel build");
  await gates.end("java");
  assert.deepEqual(gates.started.slice(4), ["java", "image"]);
  await gates.end("image");
  await gates.end("matrix");
  await gates.end("panel");
  await gates.end("harness");
  assert.equal(passed(await gates.run), true);
});

await test("after a failure nothing new starts, running gates finish, and the rest is listed as not run", async () => {
  const gates = new ManualGates(EVERY_LANE);
  await gates.end("install");
  await gates.end("panel", false);
  await gates.end("panel build");
  await gates.end("harness");
  const run = await gates.run;
  assert.deepEqual(run.results.map((entry) => entry.gate), ["install", "panel", "panel build", "harness"]);
  assert.deepEqual(run.notRun, ["java", "image", "matrix"]);
  assert.equal(passed(run), false);
});

await test("only a complete run over an unchanged and fully mapped diff is recorded, and never a quick one", () => {
  const clean: VerifyOutcome = { mode: "full", run: { results: [result("panel", true)], notRun: [] }, filesUnchanged: true, unmapped: [] };
  assert.equal(provesDiff(clean), true);
  assert.equal(provesDiff({ ...clean, mode: "e2e" }), true);
  assert.equal(provesDiff({ ...clean, mode: "quick" }), false);
  assert.equal(provesDiff({ ...clean, filesUnchanged: false }), false);
  assert.equal(provesDiff({ ...clean, unmapped: [".github/workflows/build.yml"] }), false);
  assert.equal(provesDiff({ ...clean, run: { results: [result("panel", false)], notRun: [] } }), false);
  assert.equal(provesDiff({ ...clean, run: { results: [result("panel", true)], notRun: ["java"] } }), false);
});

await test("every failed Gradle task is named once", () => {
  const output = [
    "> Task :backend:test FAILED", "> Task :minecraft:core:compileJava", "Execution failed for task ':backend:test'.", "Execution failed for task ':minecraft:core:test'.",
  ].join("\n");
  assert.deepEqual(failedGradleTasks(output), [":backend:test", ":minecraft:core:test"]);
});
