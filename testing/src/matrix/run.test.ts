import assert from "node:assert/strict";
import test from "node:test";
import { HARNESS_SLOT } from "../lib/docker/host-slot";
import type { TimingPlace } from "./scenario-timings";
import type { SuiteResult } from "../scenarios/framework/suite-summary";
import { jobOutcome, matrixJob } from "./matrix-fixtures";
import type { MatrixJob } from "./plan";
import type { JobOutcome } from "./report";
import { learnTimings, runPool } from "./run";
import type { Capacity } from "./schedule";

const TWO_LANES: Capacity = { lanes: 2, memoryBudgetMb: 8000, cpus: 4 };
const ONE_LANE: Capacity = { ...TWO_LANES, lanes: 1 };
const FIRST_LANE = HARNESS_SLOT;
const SECOND_LANE = HARNESS_SLOT + 1;
const TIMING_PLACE: TimingPlace = { topology: "standalone", line: "latest", variant: null };
const BOOT_PLACE: TimingPlace = { topology: "standalone", line: "latest", variant: "claimed" };

function job(id: string, estimateSeconds: number, exclusive: MatrixJob["exclusive"] = null): MatrixJob {
  return matrixJob({ id, estimateSeconds, exclusive, timingPlace: TIMING_PLACE, bootPlace: BOOT_PLACE, memoryMb: 1000 });
}

function outcome(finished: MatrixJob, lane: number, results: SuiteResult[] = []): JobOutcome {
  return jobOutcome(finished, results, { lane, seconds: 500 });
}

class HeldRunner {
  readonly started: string[] = [];
  private readonly held = new Map<string, () => void>();

  readonly run = async (started: MatrixJob, lane: number): Promise<JobOutcome> => {
    this.started.push(`${started.id} on ${String(lane)}`);
    return new Promise((resolve) => {
      this.held.set(started.id, () => {
        resolve(outcome(started, lane));
      });
    });
  };

  async finish(id: string): Promise<void> {
    const release = this.held.get(id);
    if (release === undefined) throw new Error(`${id} is not running`);
    release();
    await new Promise((resolve) => setImmediate(resolve));
  }
}

await test("the next job takes the lane that became free", async () => {
  const runner = new HeldRunner();
  const pool = runPool([job("short", 100), job("long", 300), job("middle", 200)], TWO_LANES, new AbortController().signal, runner.run);
  assert.deepEqual(runner.started, [`long on ${String(FIRST_LANE)}`, `middle on ${String(SECOND_LANE)}`]);
  await runner.finish("middle");
  assert.equal(runner.started.at(-1), `short on ${String(SECOND_LANE)}`);
  await runner.finish("short");
  await runner.finish("long");
  const { outcomes, notStarted } = await pool;
  assert.deepEqual(outcomes.map((finished) => finished.job.id), ["middle", "short", "long"]);
  assert.deepEqual(notStarted, []);
});

await test("a job that runs alone starts only on an idle pool and nothing starts beside it", async () => {
  const runner = new HeldRunner();
  const pool = runPool([job("before", 900), job("load", 600, "alone"), job("after", 500)], TWO_LANES, new AbortController().signal, runner.run);
  assert.deepEqual(runner.started, [`before on ${String(FIRST_LANE)}`, `after on ${String(SECOND_LANE)}`]);
  await runner.finish("after");
  assert.equal(runner.started.length, 2);
  await runner.finish("before");
  assert.deepEqual(runner.started.slice(2), [`load on ${String(FIRST_LANE)}`]);
  await runner.finish("load");
  await pool;

  const alone = new HeldRunner();
  const second = runPool([job("load", 600, "alone"), job("after", 500)], TWO_LANES, new AbortController().signal, alone.run);
  assert.deepEqual(alone.started, [`load on ${String(FIRST_LANE)}`]);
  await alone.finish("load");
  assert.deepEqual(alone.started.slice(1), [`after on ${String(FIRST_LANE)}`]);
  await alone.finish("after");
  await second;
});

await test("a job the matrix cannot run becomes a crashed outcome and the others still run", async () => {
  const { outcomes } = await runPool([job("broken", 200), job("fine", 100)], ONE_LANE, new AbortController().signal, async (started, lane) => {
    if (started.id === "broken") throw new Error("docker is gone");
    return Promise.resolve(outcome(started, lane));
  });
  assert.deepEqual(outcomes.map(({ job: finished, exitCode, crash, summary }) => ({ id: finished.id, exitCode, crash, summarized: summary !== null })), [
    { id: "broken", exitCode: 1, crash: "docker is gone", summarized: false },
    { id: "fine", exitCode: 0, crash: null, summarized: true },
  ]);
});

await test("the results so far are handed on after every job, a crashed one included", async () => {
  const saved: string[][] = [];
  await runPool([job("broken", 200), job("fine", 100)], ONE_LANE, new AbortController().signal, async (started, lane) => {
    if (started.id === "broken") throw new Error("docker is gone");
    return Promise.resolve(outcome(started, lane));
  }, (outcomes) => saved.push(outcomes.map((finished) => finished.job.id)));
  assert.deepEqual(saved, [["broken"], ["broken", "fine"]]);
});

await test("an interrupted matrix waits for the running job and leaves the rest not started", async () => {
  const runner = new HeldRunner();
  const stop = new AbortController();
  const pool = runPool([job("first", 300), job("second", 200), job("third", 100)], ONE_LANE, stop.signal, runner.run);
  stop.abort();
  await runner.finish("first");
  const { outcomes, notStarted } = await pool;
  assert.deepEqual(outcomes.map((finished) => finished.job.id), ["first"]);
  assert.deepEqual(notStarted.map((waiting) => waiting.id), ["second", "third"]);
});

interface Recorded {
  scenarios: [string, TimingPlace, number][];
  boots: [TimingPlace, number][];
  saves: number;
}

function learned(finished: JobOutcome): Recorded {
  const recorded: Recorded = { scenarios: [], boots: [], saves: 0 };
  learnTimings({
    recordScenario: (scenario, place, seconds) => {
      recorded.scenarios.push([scenario, place, seconds]);
    },
    recordBoot: (place, seconds) => {
      recorded.boots.push([place, seconds]);
    },
    save: () => {
      recorded.saves += 1;
    },
  }, finished);
  return recorded;
}

await test("only passed scenarios teach their time, and a run with a failure or a second attempt teaches no boot time", () => {
  const mixed = learned(outcome(job("suite", 600), FIRST_LANE, [
    { scenario: "smoke", status: "passed", seconds: 40 },
    { scenario: "report", status: "failed", seconds: 60 },
  ]));
  assert.deepEqual(mixed, { scenarios: [["smoke", TIMING_PLACE, 40]], boots: [], saves: 1 });
  const flaky = learned(outcome(job("suite", 600), FIRST_LANE, [
    { scenario: "smoke", status: "passed", seconds: 40 },
    { scenario: "alts", status: "passed", seconds: 30, firstAttempt: { seconds: 50, reason: "timed out" } },
  ]));
  assert.deepEqual(flaky, { scenarios: [["smoke", TIMING_PLACE, 40], ["alts", TIMING_PLACE, 30]], boots: [], saves: 1 });
});

await test("the boot time of a clean run is what its scenarios leave of the job", () => {
  const recorded = learned(outcome(job("suite", 600), FIRST_LANE, [
    { scenario: "smoke", status: "passed", seconds: 40 },
    { scenario: "alts", status: "passed", seconds: 30 },
  ]));
  assert.deepEqual(recorded.boots, [[BOOT_PLACE, 430]]);
});

await test("a run without a passed scenario teaches no boot time", () => {
  const recorded = learned(outcome(job("suite", 600), FIRST_LANE, [{ scenario: "smoke", status: "failed", seconds: 40 }]));
  assert.deepEqual(recorded.boots, []);
  assert.deepEqual(recorded.scenarios, []);
});

await test("a timed out, interrupted, or crashed run teaches nothing", () => {
  const passed = outcome(job("suite", 600), FIRST_LANE, [{ scenario: "smoke", status: "passed", seconds: 40 }]);
  const nothing: Recorded = { scenarios: [], boots: [], saves: 0 };
  assert.deepEqual(learned({ ...passed, timedOut: true }), nothing);
  assert.deepEqual(learned({ ...passed, summary: null }), nothing);
  assert.ok(passed.summary !== null);
  assert.deepEqual(learned({ ...passed, summary: { ...passed.summary, interrupted: "SIGINT" } }), nothing);
});
