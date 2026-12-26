import assert from "node:assert/strict";
import test from "node:test";
import { jobOutcome, matrixJob } from "./matrix-fixtures";
import { COVERED_TIERS, LOAD_TIER, matrixJobs, plannedScenarios, type JobTimings, type MatrixJob, type PlannedScenario } from "./plan";
import type { SavedRun } from "./saved-runs";
import { matrixRequest, selectJobs, type MatrixHistory, type MatrixRequestText } from "./selection";

const TIMINGS: JobTimings = { scenarioSeconds: () => 30, bootSeconds: () => 90 };
const NOW = Date.parse("2026-12-26T08:00:00.000Z");
const INPUTS = "same-inputs";
const NO_HISTORY: MatrixHistory = { runs: [], inputs: INPUTS, now: NOW };

function request(text: Partial<MatrixRequestText> = {}) {
  return matrixRequest({ tier: undefined, only: undefined, lines: undefined, failed: false, continue: false, ...text });
}

function savedRun(jobs: readonly MatrixJob[], failing: (planned: PlannedScenario) => boolean): SavedRun {
  return {
    name: "earlier",
    startedAt: new Date(NOW - 1000),
    inputs: INPUTS,
    plan: jobs.map(({ id, place, scenarios }) => ({ id, place, scenarios })),
    jobs: jobs.map((job) => jobOutcome(job, plannedScenarios([job]).map((planned) => ({ scenario: planned.scenario, status: failing(planned) ? "failed" : "passed" })))),
  };
}

function placesOf(jobs: readonly MatrixJob[]): string[] {
  return plannedScenarios(jobs).map(({ scenario, place }) => `${scenario} @ ${place}`).sort();
}

await test("the tier is quick by default, and the tiers with their own lines can share a run", () => {
  assert.deepEqual(request().tiers, ["quick"]);
  assert.deepEqual(request({ tier: "full, fabric,full" }).tiers, ["full", "fabric"]);
  assert.deepEqual(request({ tier: "all" }).tiers, COVERED_TIERS);
});

await test("a tier that runs by itself, an unknown tier, and an empty list are refused", () => {
  for (const tier of ["quick,full", "ci,fabric", "load,full", "quick,ci"]) assert.throws(() => request({ tier }), /can share a run$/, tier);
  assert.throws(() => request({ tier: "paper" }), /^Error: --tier must be one of quick, ci, full, .*, not paper$/);
  assert.throws(() => request({ only: " , " }), /^Error: --only needs at least one name$/);
});

await test("--failed and --continue exclude each other, and a measurement is never carried over", () => {
  assert.throws(() => request({ failed: true, continue: true }), /use one of them$/);
  assert.throws(() => request({ tier: LOAD_TIER, continue: true }), /leave --continue out$/);
  assert.equal(request({ tier: LOAD_TIER, failed: true }).savedResults, "rerun-failed");
  assert.equal(request({ continue: true }).savedResults, "carry-passes");
});

await test("without a selection the whole tier runs and only the load scenarios are named as left out", () => {
  const selected = selectJobs(request({ tier: "ci" }), TIMINGS, NO_HISTORY);
  assert.deepEqual(selected.jobs, matrixJobs("ci", TIMINGS));
  assert.deepEqual([selected.partial, selected.notCovered, selected.carried], [false, null, []]);
  const all = selectJobs(request({ tier: "all" }), TIMINGS, NO_HISTORY);
  assert.deepEqual(all.jobs, COVERED_TIERS.flatMap((tier) => matrixJobs(tier, TIMINGS)));
  assert.match(all.notCovered ?? "", /^Not covered here: /);
});

await test("--only and --lines keep the places that match both and call the run partial", () => {
  const selected = selectJobs(request({ tier: "full", only: "smoke,gui", lines: "folia" }), TIMINGS, NO_HISTORY);
  assert.ok(selected.jobs.length > 0);
  for (const { scenario, line } of plannedScenarios(selected.jobs)) assert.ok(["smoke", "gui"].includes(scenario) && line === "folia", `${scenario} on ${line}`);
  assert.equal(selected.partial, true);
  assert.equal(selected.notCovered, "Partial: only smoke and gui; only on folia.");
});

await test("a name the tier does not run is refused with the valid ones, and so is a selection without a place", () => {
  assert.throws(() => selectJobs(request({ tier: "ci", only: "smoke,no-such" }), TIMINGS, NO_HISTORY), /^Error: --only: --tier ci does not run no-such \(valid: .*smoke/);
  assert.throws(() => selectJobs(request({ tier: "ci", lines: "folia" }), TIMINGS, NO_HISTORY), /^Error: --lines: --tier ci does not run folia \(valid: latest\)$/);
  assert.throws(() => selectJobs(request({ tier: "full", only: "cloudflare-tunnel", lines: "folia" }), TIMINGS, NO_HISTORY), /runs none of the scenarios of --only on the lines of --lines$/);
});

await test("--failed runs exactly what did not pass, at its place, and names the run it read", () => {
  const jobs = matrixJobs("full", TIMINGS);
  const failing = ({ scenario, line }: PlannedScenario) => scenario === "setup-wizard" && line === "folia";
  const selected = selectJobs(request({ tier: "full", failed: true }), TIMINGS, { ...NO_HISTORY, runs: [savedRun(jobs, failing)] });
  assert.deepEqual(placesOf(selected.jobs), placesOf(jobs.map((job) => ({ ...job, scenarios: job.scenarios.filter((scenario) => failing({ scenario, place: job.place, line: job.line })) }))));
  for (const job of selected.jobs) assert.ok(job.flags.includes("--defer-setup"), job.id);
  assert.equal(selected.notCovered, "Partial: only what did not pass in earlier.");
});

await test("--failed says how many places have no saved result", () => {
  const quick = matrixJobs("quick", TIMINGS);
  const selected = selectJobs(request({ failed: true }), TIMINGS, { ...NO_HISTORY, runs: [savedRun(quick.slice(0, 1), () => true)] });
  assert.deepEqual(placesOf(selected.jobs), placesOf(quick.slice(0, 1)));
  assert.equal(selected.notCovered, `Partial: only what did not pass in earlier; ${String(plannedScenarios(quick.slice(1)).length)} planned scenario places without a saved result are left out (run them without --failed).`);
});

await test("--failed does not call a tier without failures done while some of its places have no saved result", () => {
  const quick = matrixJobs("quick", TIMINGS);
  const missing = plannedScenarios(quick.slice(1)).length;
  assert.ok(missing > 0);
  assert.throws(
    () => selectJobs(request({ failed: true }), TIMINGS, { ...NO_HISTORY, runs: [savedRun(quick.slice(0, 1), () => false)] }),
    new RegExp(`failed in the saved runs; ${String(missing)} planned scenario places without a saved result are left out \\(run them without --failed\\)$`),
  );
});

await test("--failed is refused when no saved run fits and when nothing failed", () => {
  const failed = request({ failed: true });
  assert.throws(() => selectJobs(failed, TIMINGS, NO_HISTORY), /no saved run holds a result/);
  assert.throws(() => selectJobs(failed, TIMINGS, { ...NO_HISTORY, runs: [savedRun([matrixJob({ place: "gone" })], () => true)] }), /no saved run holds a result/);
  assert.throws(() => selectJobs(failed, TIMINGS, { ...NO_HISTORY, runs: [savedRun(matrixJobs("quick", TIMINGS), () => false)] }), /failed in the saved runs$/);
});

await test("--continue leaves every place either in a job or carried over, never in both", () => {
  const jobs = matrixJobs("full", TIMINGS);
  const history: MatrixHistory = { ...NO_HISTORY, runs: [savedRun(jobs, ({ scenario }) => scenario === "gui")] };
  const selected = selectJobs(request({ tier: "full", continue: true }), TIMINGS, history);
  assert.deepEqual(new Set(selected.jobs.flatMap((job) => job.scenarios)), new Set(["gui"]));
  const carried = selected.carried.map(({ result, place }) => `${result.scenario} @ ${place}`);
  assert.deepEqual([...placesOf(selected.jobs), ...carried].sort(), placesOf(jobs));
  assert.equal(selected.partial, false);
  const everything = selectJobs(request({ tier: "full", continue: true }), TIMINGS, { ...NO_HISTORY, runs: [savedRun(jobs, () => false)] });
  assert.deepEqual(everything.jobs, []);
});
