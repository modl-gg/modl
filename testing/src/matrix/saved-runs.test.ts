import assert from "node:assert/strict";
import { existsSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { removePath, writeJson, writeText } from "../lib/util";
import type { SuiteResult } from "../scenarios/framework/suite-summary";
import { jobOutcome, matrixJob, matrixRun, suiteSummary } from "./matrix-fixtures";
import type { PlannedScenario } from "./plan";
import type { JobOutcome } from "./report";
import { carriedPasses, failedPlaces, loadSavedRuns, saveRun, type SavedRun } from "./saved-runs";

const HOUR_MS = 60 * 60 * 1000;
const START = Date.parse("2026-12-20T08:00:00.000Z");
const INPUTS = "same-inputs";
const JOB = matrixJob({ id: "part1", scenarios: ["smoke", "gui"] });
const LATER_JOB = matrixJob({ id: "part2", scenarios: ["report"] });
const PLANNED: readonly PlannedScenario[] = ["smoke", "gui", "report"].map((scenario) => ({ scenario, place: "standalone@latest", line: "latest" }));
const passed = (scenario: string): SuiteResult => ({ scenario, status: "passed", seconds: 10 });
const BOTH_PASSED: SuiteResult[] = [passed("smoke"), passed("gui")];

interface Written {
  name: string;
  afterHours: number;
  outcomes: readonly JobOutcome[];
  finished?: boolean;
  inputs?: string | null;
}

function savedRuns(written: readonly Written[], prepare: (directory: string) => void = () => undefined): SavedRun[] {
  const directory = mkdtempSync(join(tmpdir(), "modl-matrix-runs-"));
  try {
    for (const { name, afterHours, outcomes, finished = true, inputs = INPUTS } of written) {
      const summary = saveRun(join(directory, name), matrixRun(outcomes, { startedAt: new Date(START + afterHours * HOUR_MS), finished, jobs: [JOB, LATER_JOB] }), inputs);
      assert.ok(existsSync(summary));
    }
    prepare(directory);
    return loadSavedRuns(directory, START + 24 * HOUR_MS);
  } finally {
    removePath(directory);
  }
}

function carried(runs: readonly SavedRun[], inputs: string | null = INPUTS, hours = 24): string[] {
  return carriedPasses(PLANNED, runs, inputs, START + hours * HOUR_MS).map(({ run, result }) => `${result.scenario} from ${run}`);
}

function failed(runs: readonly SavedRun[]): string[] {
  return failedPlaces(PLANNED, runs).places.map(({ scenario }) => scenario);
}

await test("a run stopped after its first job keeps what passed and names what never ran", () => {
  const runs = savedRuns([{ name: "killed", afterHours: 0, finished: false, outcomes: [jobOutcome(JOB, BOTH_PASSED)] }]);
  assert.deepEqual(carried(runs), ["smoke from killed", "gui from killed"]);
  assert.deepEqual(failed(runs), ["report"]);
  assert.deepEqual(failed(savedRuns([{ name: "killed", afterHours: 0, finished: false, outcomes: [] }])), ["smoke", "gui", "report"]);
});

await test("only a pass counts as passed, a flaky one included, and a known breakage is neither carried nor run again as a failure", () => {
  const flaky: SuiteResult = { ...passed("smoke"), firstAttempt: { reason: "late" } };
  const withSecond = (second: SuiteResult) => savedRuns([{ name: "run", afterHours: 0, outcomes: [jobOutcome(JOB, [flaky, second]), jobOutcome(LATER_JOB, [passed("report")])] }]);
  for (const status of ["failed", "inconclusive", "skipped"] as const) {
    const runs = withSecond({ scenario: "gui", status });
    assert.deepEqual(carried(runs), ["smoke from run", "report from run"], status);
    assert.deepEqual(failed(runs), ["gui"], status);
  }
  const broken = withSecond({ scenario: "gui", status: "known-broken" });
  assert.deepEqual(carried(broken), ["smoke from run", "report from run"]);
  assert.deepEqual(failed(broken), []);
});

await test("a job that proves nothing leaves all its scenarios unproven, for both uses", () => {
  const summary = suiteSummary(BOTH_PASSED);
  const proofless: Record<string, JobOutcome> = {
    "a failed claimed start": jobOutcome(JOB, [{ scenario: "claimed-start", status: "failed" }, ...BOTH_PASSED]),
    "an unclean teardown": jobOutcome(JOB, [], { summary: { ...summary, teardown: { clean: false } } }),
    "no teardown": jobOutcome(JOB, [], { summary: { ...summary, teardown: null } }),
    "changed inputs": jobOutcome(JOB, BOTH_PASSED, { inputsUnchanged: false }),
    "no summary": jobOutcome(JOB, [], { summary: null, exitCode: 1 }),
    "an exit nobody explains": jobOutcome(JOB, BOTH_PASSED, { exitCode: 1 }),
  };
  for (const [name, outcome] of Object.entries(proofless)) {
    const runs = savedRuns([{ name: "run", afterHours: 0, outcomes: [outcome, jobOutcome(LATER_JOB, [passed("report")])] }]);
    assert.deepEqual(carried(runs), ["report from run"], name);
    assert.deepEqual(failed(runs), ["smoke", "gui"], name);
  }
});

await test("the scenarios an interrupted job finished still count", () => {
  const interrupted = jobOutcome(JOB, [], { summary: suiteSummary([passed("smoke")], { interrupted: "SIGINT", ok: false }), exitCode: 130 });
  const runs = savedRuns([{ name: "run", afterHours: 0, outcomes: [interrupted, jobOutcome(LATER_JOB, [passed("report")])] }]);
  assert.deepEqual(carried(runs), ["smoke from run", "report from run"]);
  assert.deepEqual(failed(runs), ["gui"]);
});

await test("the newest result decides, and a later run that never reached a scenario takes no pass away", () => {
  const first = { name: "first", afterHours: 0, outcomes: [jobOutcome(JOB, BOTH_PASSED), jobOutcome(LATER_JOB, [{ scenario: "report", status: "failed" }])] } satisfies Written;
  const second = { name: "second", afterHours: 1, outcomes: [jobOutcome(JOB, [{ scenario: "smoke", status: "failed" }, passed("gui")])] } satisfies Written;
  const runs = savedRuns([second, first]);
  assert.deepEqual(runs.map((run) => run.name), ["first", "second"]);
  assert.deepEqual(carried(runs), ["gui from second"]);
  assert.deepEqual(failed(runs), ["smoke", "report"]);
  assert.deepEqual(failedPlaces(PLANNED, runs).runs, ["second"]);
  const stopped = savedRuns([first, { name: "stopped", afterHours: 1, outcomes: [] }]);
  assert.deepEqual(carried(stopped), ["smoke from first", "gui from first"]);
});

await test("passes are carried only for the same inputs and for three days", () => {
  const outcomes = [jobOutcome(JOB, BOTH_PASSED)];
  const runs = savedRuns([{ name: "run", afterHours: 0, outcomes }]);
  assert.deepEqual(carried(runs, "other-inputs"), []);
  assert.deepEqual(carried(runs, null), []);
  assert.equal(carried(runs, INPUTS, 72).length, 2);
  assert.deepEqual(carried(runs, INPUTS, 73), []);
  assert.deepEqual(carried(savedRuns([{ name: "unknown", afterHours: 0, outcomes, inputs: null }]), null), []);
});

await test("places that are not planned any more are dropped, and planned ones without a result are counted", () => {
  const runs = savedRuns([{ name: "run", afterHours: 0, outcomes: [] }]);
  const moved: PlannedScenario = { scenario: "smoke", place: "network@latest", line: "latest" };
  const { places, withoutResult } = failedPlaces([moved, ...PLANNED.slice(0, 1)], runs);
  assert.deepEqual(places, PLANNED.slice(0, 1));
  assert.equal(withoutResult, 1);
});

await test("files of an older format, broken files, and runs past the retention are skipped", () => {
  const outcomes = [jobOutcome(JOB, BOTH_PASSED)];
  const runs = savedRuns([{ name: "good", afterHours: 0, outcomes }, { name: "ancient", afterHours: -15 * 24, outcomes }], (directory) => {
    writeJson(join(directory, "older-format", "summary.json"), { tier: "full", jobs: [], notStarted: [] });
    writeText(join(directory, "broken", "summary.json"), "{");
    writeText(join(directory, "without-summary", "job.log"), "");
    writeText(join(directory, "stray-file"), "");
  });
  assert.deepEqual(runs.map((run) => run.name), ["good"]);
  assert.deepEqual(loadSavedRuns(join(tmpdir(), "modl-matrix-no-such-directory"), START), []);
});
