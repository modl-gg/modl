import assert from "node:assert/strict";
import test from "node:test";
import { SetupPhases } from "../lib/contract";
import { corePlatform, dataHost } from "../lib/topologies/index";
import { notApplicableReason, type Scenario } from "../scenarios/framework";
import { SCENARIOS } from "../scenarios/index";
import { setupWizard } from "../scenarios/setup";
import { isDedicatedSetup, matrixJobs, MATRIX_TIERS, PRESET_OWNER, splitIntoParts, stageFlags, stageOptions, stageServes, tierPlan, type JobTimings, type MatrixJob, type Stage } from "./plan";

function fixedTimings(scenarioSeconds: number): JobTimings {
  return { scenarioSeconds: () => scenarioSeconds, bootSeconds: () => 90 };
}

function stageKey(job: MatrixJob): string {
  return [job.topology, job.line, ...job.flags].join(" ");
}

function jobsWith(jobs: readonly MatrixJob[], scenario: Scenario): MatrixJob[] {
  return jobs.filter((job) => job.scenarios.includes(scenario.name));
}

function placesOf(jobs: readonly MatrixJob[], scenario: Scenario): Set<string> {
  return new Set(jobsWith(jobs, scenario).map(stageKey));
}

function coveredStages(stages: readonly Stage[]): Stage[] {
  return stages.filter((stage) => stage.scenarios === null);
}

function appliesTo(scenario: Scenario, stage: Stage): boolean {
  return stageServes(scenario, stageOptions(stage));
}

function ordinary(scenario: Scenario): boolean {
  return scenario.setupPhase === undefined;
}

for (const tier of MATRIX_TIERS) {
  await test(`the ${tier} tier places every scenario that applies to one of its stages`, () => {
    const plan = tierPlan(tier);
    const jobs = matrixJobs(tier, fixedTimings(30));
    const placed = new Set(jobs.flatMap((job) => job.scenarios));
    const covered = coveredStages(plan.stages);
    const deferred = covered.filter((stage) => stage.request.deferSetup === true);
    for (const scenario of SCENARIOS) {
      if (scenario === setupWizard) continue;
      const candidates = isDedicatedSetup(scenario) ? deferred : covered;
      const listed = plan.stages.some((stage) => stage.scenarios?.includes(scenario) === true);
      if (listed || candidates.some((stage) => appliesTo(scenario, stage))) assert.ok(placed.has(scenario.name), `${scenario.name} has no job in the ${tier} tier`);
    }
  });
}

await test("the full tier repeats a scenario only where its coverage asks", () => {
  const plan = tierPlan("full");
  const jobs = matrixJobs("full", fixedTimings(30));
  const covered = coveredStages(plan.stages);
  for (const scenario of SCENARIOS.filter(ordinary)) {
    const places = placesOf(jobs, scenario);
    const lines = new Set(jobsWith(jobs, scenario).map((job) => job.line));
    const listedIn = plan.stages.filter((stage) => stage.scenarios?.includes(scenario) === true).length;
    const applicable = covered.filter((stage) => appliesTo(scenario, stage) && (scenario.coverage.lines === "every" || stage.line === plan.reference));
    if (scenario.coverage.lines === "reference") assert.deepEqual([...lines], applicable.length === 0 ? [] : [plan.reference], `${scenario.name} left the reference line`);
    switch (scenario.coverage.topologies) {
      case "every":
        assert.equal(places.size, applicable.length + listedIn, `${scenario.name} runs on every stage it applies to`);
        break;
      case "one-per-core-platform":
        assert.equal(places.size, new Set(applicable.map((stage) => corePlatform(stageOptions(stage)))).size, `${scenario.name} runs once per core platform`);
        break;
      case "one-per-voice-host":
        assert.equal(places.size, new Set(applicable.map((stage) => `${stage.line}@${corePlatform(stageOptions(stage))}+${stageOptions(stage).voice}`)).size, `${scenario.name} runs once per line, core platform, and voice plugin`);
        break;
      case "one-per-backend":
        assert.equal(places.size, new Set(applicable.map((stage) => `${stage.line}@${dataHost(stageOptions(stage))}`)).size, `${scenario.name} runs once per backend and line`);
        break;
      case "one":
        assert.equal(places.size, new Set(applicable.map((stage) => stage.line)).size, `${scenario.name} runs once per line`);
        break;
    }
  }
});

await test("every job of a stage that defers setup starts with the setup wizard where the wizard applies", () => {
  const plan = tierPlan("full");
  const jobs = matrixJobs("full", fixedTimings(30));
  const deferred = coveredStages(plan.stages).filter((stage) => stage.request.deferSetup === true);
  assert.ok(deferred.length > 0);
  for (const stage of deferred) {
    const suites = jobs.filter((job) => job.topology === stage.topology && job.line === stage.line && stageKey(job) === [stage.topology, stage.line, ...stageFlags(stage.request)].join(" ") && !SCENARIOS.some((scenario) => isDedicatedSetup(scenario) && job.scenarios[0] === scenario.name));
    assert.ok(suites.length > 0, `${stage.topology} ${stage.line} has no suite`);
    const lead = notApplicableReason(setupWizard, stageOptions(stage)) === null ? setupWizard.name : undefined;
    for (const job of suites) assert.equal(job.scenarios[0] === setupWizard.name ? setupWizard.name : undefined, lead, job.id);
  }
});

await test("each setup variant gets its own fresh job that defers setup, with a preset owner for the owner sign-in phase", () => {
  const jobs = matrixJobs("full", fixedTimings(30));
  const variants = SCENARIOS.filter(isDedicatedSetup);
  assert.ok(variants.length > 0);
  for (const scenario of variants) {
    const dedicated = jobsWith(jobs, scenario);
    assert.ok(dedicated.length > 0, `${scenario.name} has no job`);
    for (const job of dedicated) {
      assert.deepEqual(job.scenarios, [scenario.name], job.id);
      assert.ok(job.flags.includes("--defer-setup"), job.id);
      const presetOwner = job.flags.join(" ").includes(`--admin-email ${PRESET_OWNER}`);
      assert.equal(presetOwner, scenario.setupPhase === SetupPhases.ownerSignIn, job.id);
    }
  }
});

await test("the quick and ci tiers run exactly their listed scenarios without deferring setup", () => {
  for (const tier of ["quick", "ci"] as const) {
    const plan = tierPlan(tier);
    const jobs = matrixJobs(tier, fixedTimings(30));
    assert.equal(jobs.length, plan.stages.length);
    for (const [index, stage] of plan.stages.entries()) assert.deepEqual(jobs[index]?.scenarios, stage.scenarios?.map((scenario) => scenario.name));
    for (const job of jobs) assert.ok(!job.flags.includes("--defer-setup"), job.id);
  }
});

await test("the quick and ci tiers carry voice jobs, so voice scenarios never drop out of planning", () => {
  for (const tier of ["quick", "ci"] as const) {
    const voiceJobs = matrixJobs(tier, fixedTimings(30)).filter((job) => job.flags.includes("--voice"));
    assert.ok(voiceJobs.some((job) => job.topology === "standalone"), `${tier} has no standalone voice job`);
    if (tier === "quick") assert.ok(voiceJobs.some((job) => job.topology === "network"), "quick has no network voice job");
    for (const job of voiceJobs) assert.ok(job.scenarios.length > 0, job.id);
  }
});

await test("voice stages run only voice scenarios, and every voice scenario has a place in the full tier", () => {
  const plan = tierPlan("full");
  const jobs = matrixJobs("full", fixedTimings(30));
  for (const job of jobs) {
    const voiced = job.flags.includes("--voice");
    for (const name of job.scenarios.filter((scenario) => scenario !== setupWizard.name)) {
      const scenario = SCENARIOS.find((candidate) => candidate.name === name);
      assert.equal(scenario?.voice !== undefined, voiced, `${name} in ${job.id}`);
    }
  }
  const voiceStages = coveredStages(plan.stages).filter((stage) => stage.request.voice !== undefined);
  for (const scenario of SCENARIOS.filter((candidate) => candidate.voice !== undefined)) {
    if (!voiceStages.some((stage) => appliesTo(scenario, stage))) continue;
    assert.ok(jobsWith(jobs, scenario).length > 0, `${scenario.name} has no voice job in the full tier`);
  }
});

await test("per voice host coverage places a voice scenario once per core platform and voice plugin, on every line it applies to", () => {
  const plan = tierPlan("full");
  const jobs = matrixJobs("full", fixedTimings(30));
  for (const scenario of SCENARIOS.filter((candidate) => candidate.coverage.topologies === "one-per-voice-host")) {
    const applicable = coveredStages(plan.stages).filter((stage) => appliesTo(scenario, stage));
    const hosts = new Set(applicable.map((stage) => `${stage.line} ${corePlatform(stageOptions(stage))} ${stageOptions(stage).voice}`));
    assert.equal(placesOf(jobs, scenario).size, hosts.size, scenario.name);
    const lines = new Set(applicable.map((stage) => stage.line));
    assert.deepEqual(new Set(jobsWith(jobs, scenario).map((job) => job.line)), lines, scenario.name);
  }
  for (const loader of ["fabric", "neoforge", "forge"] as const) {
    const modJobs = matrixJobs(loader, fixedTimings(30));
    assert.ok(modJobs.some((job) => job.flags.includes("--voice")), `${loader} has no voice job`);
  }
});

await test("parts take the longest scenario first into the lightest part and keep the original order", () => {
  const seconds: Record<string, number> = { a: 400, b: 300, c: 200, d: 100 };
  const parts = splitIntoParts(["a", "b", "c", "d"], (name) => seconds[name] ?? 0, 600, (name) => name);
  assert.deepEqual(parts, [["a", "d"], ["b", "c"]]);
  assert.deepEqual(splitIntoParts(["a", "b"], () => 10, 600, (name) => name), [["a", "b"]]);
  assert.deepEqual(splitIntoParts([], () => 10, 600, (name: string) => name), [[]]);
});

await test("a stage longer than the part target is split into parts that each boot fresh with the wizard first", () => {
  const jobs = matrixJobs("full", fixedTimings(300));
  const parts = jobs.filter((job) => job.id.startsWith("standalone-latest-part") && !job.flags.includes("--voice"));
  assert.ok(parts.length > 1);
  const scenarios = parts.flatMap((job) => job.scenarios.slice(1));
  assert.equal(new Set(scenarios).size, scenarios.length);
  for (const job of parts) {
    assert.equal(job.scenarios[0], setupWizard.name, job.id);
    assert.equal(job.estimateSeconds, 90 + 300 * job.scenarios.length, job.id);
  }
});

await test("an exclusive scenario gets a job of its own, marked exclusive, behind the setup wizard where setup is deferred", () => {
  const jobs = matrixJobs("full", fixedTimings(30));
  for (const scenario of SCENARIOS.filter((candidate) => candidate.exclusive === true)) {
    const own = jobsWith(jobs, scenario);
    assert.ok(own.length > 0, `${scenario.name} has no job`);
    for (const job of own) {
      assert.ok(job.exclusive, job.id);
      assert.deepEqual(job.scenarios.filter((name) => name !== setupWizard.name), [scenario.name], job.id);
      assert.equal(job.scenarios.includes(setupWizard.name), job.flags.includes("--defer-setup"), job.id);
    }
  }
  for (const job of jobs.filter((candidate) => candidate.exclusive)) {
    assert.ok(job.scenarios.some((name) => SCENARIOS.some((scenario) => scenario.name === name && scenario.exclusive === true)), job.id);
  }
});
