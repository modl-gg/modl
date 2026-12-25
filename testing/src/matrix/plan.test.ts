import assert from "node:assert/strict";
import test from "node:test";
import { SetupPhases } from "../lib/contract";
import { MOD_LOADERS } from "../lib/mod-targets";
import { corePlatform, dataHost } from "../lib/topologies/index";
import { notApplicableReason, type Scenario } from "../scenarios/framework";
import { SCENARIOS } from "../scenarios/index";
import { setupWizard } from "../scenarios/setup";
import {
  isDedicatedSetup, LOAD_TIER, leftToLoadTier, MATRIX_TIERS, matrixJobs, outsideEveryTier, PRESET_OWNER, splitIntoParts, stageFlags, stageOptions, stageServes, SUITE_TIERS, tierPlan,
  type JobTimings, type MatrixJob, type Stage, type SuiteTier,
} from "./plan";

const TIERS_WITH_LOAD = ["full", ...MOD_LOADERS] as const;
const START_FLAGS: ReadonlySet<string> = new Set(["--defer-setup", "--claim"]);

function fixedTimings(scenarioSeconds: number): JobTimings {
  return { scenarioSeconds: () => scenarioSeconds, bootSeconds: () => 90 };
}

function serverKind(topology: string, line: string, flags: readonly string[]): string {
  return [topology, line, ...flags.filter((flag) => !START_FLAGS.has(flag))].join(" ");
}

function stageKey(job: MatrixJob): string {
  return serverKind(job.topology, job.line, job.flags);
}

function kindOf(stage: Stage): string {
  return serverKind(stage.topology, stage.line, stageFlags(stage.request));
}

function allJobs(tier: SuiteTier, timings: JobTimings): MatrixJob[] {
  const lines = new Set(tierPlan(tier).stages.map((stage) => stage.line));
  return [...matrixJobs(tier, timings), ...matrixJobs(LOAD_TIER, timings).filter((job) => lines.has(job.line))];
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

for (const tier of SUITE_TIERS) {
  await test(`the ${tier} tier places every scenario that applies to one of its stages`, () => {
    const plan = tierPlan(tier);
    const jobs = tier === "quick" || tier === "ci" ? matrixJobs(tier, fixedTimings(30)) : allJobs(tier, fixedTimings(30));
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
  const jobs = allJobs("full", fixedTimings(30));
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

function coverageGroup(scenario: Scenario, stage: Stage): string {
  const options = stageOptions(stage);
  switch (scenario.coverage.topologies) {
    case "every":
      return kindOf(stage);
    case "one-per-core-platform":
      return corePlatform(options);
    case "one-per-voice-host":
      return `${stage.line} ${corePlatform(options)} ${options.voice}`;
    case "one-per-backend":
      return `${stage.line} ${dataHost(options)}`;
    case "one":
      return stage.line;
  }
}

function declaredPlaces(tier: SuiteTier): string[] {
  const plan = tierPlan(tier);
  return SCENARIOS.filter(ordinary).flatMap((scenario) => {
    const applicable = coveredStages(plan.stages)
      .filter((stage) => appliesTo(scenario, stage) && (scenario.coverage.lines === "every" || stage.line === plan.reference));
    const listed = plan.stages.filter((stage) => stage.scenarios?.includes(scenario) === true);
    const groups = [...new Set(applicable.map((stage) => coverageGroup(scenario, stage)))];
    const chosen = groups.map((name) => {
      const group = applicable.filter((stage) => coverageGroup(scenario, stage) === name);
      const preferred = scenario.topologies.find((topology) => group.some((stage) => stage.topology === topology));
      return group.find((stage) => stage.topology === preferred);
    });
    return [...chosen, ...listed].flatMap((stage) => (stage === undefined ? [] : [`${scenario.name} @ ${kindOf(stage)}`]));
  }).sort();
}

for (const tier of TIERS_WITH_LOAD) {
  for (const seconds of [30, 300]) {
    await test(`the ${tier} tier and its share of the load tier are exactly the declared places, at ${String(seconds)} seconds a scenario`, () => {
      const ordinaryNames = new Set(SCENARIOS.filter(ordinary).map((scenario) => scenario.name));
      const planned = allJobs(tier, fixedTimings(seconds))
        .flatMap((job) => job.scenarios.filter((name) => ordinaryNames.has(name)).map((name) => `${name} @ ${stageKey(job)}`));
      assert.deepEqual(planned.sort(), declaredPlaces(tier));
    });

    await test(`the ${tier} tier runs the setup wizard once per kind of server that defers setup, at ${String(seconds)} seconds a scenario`, () => {
      const jobs = matrixJobs(tier, fixedTimings(seconds));
      const expected = coveredStages(tierPlan(tier).stages)
        .filter((stage) => stage.request.deferSetup === true && notApplicableReason(setupWizard, stageOptions(stage)) === null).map(kindOf);
      const wizards = jobsWith(jobs, setupWizard);
      assert.deepEqual(wizards.map(stageKey).sort(), expected.sort());
      for (const job of wizards) {
        assert.equal(job.scenarios[0], setupWizard.name, job.id);
        assert.ok(job.flags.includes("--defer-setup") && !job.flags.includes("--claim"), job.id);
      }
      const deferring = jobs.filter((job) => job.flags.includes("--defer-setup"));
      for (const job of deferring) {
        assert.ok(SCENARIOS.some((scenario) => scenario.name === job.scenarios[0] && scenario.setupPhase !== undefined), job.id);
      }
    });
  }
}

await test("the load tier holds every load scenario and nothing else, each in its own job on a claimed server", () => {
  const jobs = matrixJobs(LOAD_TIER, fixedTimings(30));
  const exclusive = new Set(SCENARIOS.filter((scenario) => scenario.exclusive !== undefined).map((scenario) => scenario.name));
  assert.deepEqual(new Set(jobs.flatMap((job) => job.scenarios)), exclusive);
  assert.equal(new Set(jobs.map((job) => job.id)).size, jobs.length);
  for (const job of jobs) {
    assert.equal(job.scenarios.length, 1, job.id);
    const [declared] = SCENARIOS.filter((scenario) => job.scenarios.includes(scenario.name));
    assert.equal(job.exclusive, declared?.exclusive, job.id);
    assert.equal(job.retryFailed, job.exclusive === "alone", job.id);
    assert.ok(!job.flags.includes("--defer-setup"), job.id);
  }
});

await test("every other tier runs no load scenario and names the ones it leaves out", () => {
  const timings = fixedTimings(30);
  for (const tier of SUITE_TIERS) for (const job of matrixJobs(tier, timings)) {
    assert.equal(job.exclusive, null, job.id);
    assert.ok(job.retryFailed, job.id);
  }
  const left = new Set(TIERS_WITH_LOAD.flatMap((tier) => leftToLoadTier(tier, timings)));
  assert.deepEqual(left, new Set(matrixJobs(LOAD_TIER, timings).flatMap((job) => job.scenarios)));
  assert.deepEqual(leftToLoadTier(LOAD_TIER, timings), []);
});

await test("a scenario either runs in a tier or declares why none runs it", () => {
  const timings = fixedTimings(30);
  const planned = new Set(MATRIX_TIERS.flatMap((tier) => matrixJobs(tier, timings)).flatMap((job) => job.scenarios));
  const unplanned = SCENARIOS.filter((scenario) => !planned.has(scenario.name)).map((scenario) => scenario.name);
  assert.deepEqual(outsideEveryTier().map(({ scenario }) => scenario), unplanned);
});

await test("boot times of claimed servers are kept apart from servers that wait for the wizard, scenario times are not", () => {
  const jobs = [...matrixJobs("full", fixedTimings(300)), ...matrixJobs(LOAD_TIER, fixedTimings(300))];
  const bootKey = (job: MatrixJob) => [job.bootPlace.topology, job.bootPlace.line, job.bootPlace.variant].join("|");
  const deferred = new Set(jobs.filter((job) => job.flags.includes("--defer-setup")).map(bootKey));
  const claimed = new Set(jobs.filter((job) => !job.flags.includes("--defer-setup")).map(bootKey));
  assert.ok(deferred.size > 0 && claimed.size > 0);
  assert.deepEqual([...deferred].filter((place) => claimed.has(place)), []);
  for (const job of jobs) assert.ok(job.timingPlace.variant?.includes("claimed") !== true, job.id);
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

await test("voice stages run only voice scenarios, and every voice scenario has a place in the full or load tier", () => {
  const plan = tierPlan("full");
  const jobs = allJobs("full", fixedTimings(30));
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
    assert.ok(jobsWith(jobs, scenario).length > 0, `${scenario.name} has no voice job`);
  }
});

await test("per voice host coverage places a voice scenario once per core platform and voice plugin, on every line it applies to", () => {
  const plan = tierPlan("full");
  const jobs = allJobs("full", fixedTimings(30));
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
  assert.deepEqual(splitIntoParts(["a", "b", "c", "d"], (name) => seconds[name] ?? 0, 600, (name) => name, 250), [["c"], ["a"], ["b", "d"]]);
});

await test("a stage longer than the part target is split into parts that each boot fresh, the first with the wizard and the others claimed", () => {
  const jobs = matrixJobs("full", fixedTimings(300));
  const parts = jobs.filter((job) => job.id.startsWith("standalone-latest-part") && !job.flags.includes("--voice"));
  assert.ok(parts.length > 1);
  const [first, ...later] = parts;
  assert.equal(first?.scenarios[0], setupWizard.name);
  assert.deepEqual(first.flags, ["--defer-setup"]);
  for (const job of later) assert.deepEqual(job.flags, ["--claim"], job.id);
  const scenarios = parts.flatMap((job) => job.scenarios);
  assert.equal(new Set(scenarios).size, scenarios.length);
  for (const job of parts) {
    assert.ok(job.scenarios.length > 0, job.id);
    assert.equal(job.estimateSeconds, 90 + 300 * job.scenarios.length, job.id);
  }
});
