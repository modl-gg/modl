import assert from "node:assert/strict";
import test from "node:test";
import { activeJob, expectedEnd, jobCpus, nextJobIndex, runsAlone, simulatedSeconds, startOrder, type Capacity, type SchedulableJob } from "./schedule";

function job(estimateSeconds: number, memoryMb: number): SchedulableJob {
  return { estimateSeconds, memoryMb, exclusive: null };
}

function loadJob(estimateSeconds: number, memoryMb: number): SchedulableJob {
  return { estimateSeconds, memoryMb, exclusive: "load" };
}

function exclusiveJob(estimateSeconds: number, memoryMb: number): SchedulableJob {
  return { estimateSeconds, memoryMb, exclusive: "alone" };
}

const ROOMY: Capacity = { lanes: 3, memoryBudgetMb: 4000, cpus: 6 };

await test("jobs start only while their memory fits the budget", () => {
  const running = [activeJob(job(100, 2000), 0), activeJob(job(100, 1500), 0)];
  assert.equal(nextJobIndex([job(50, 500)], running, 0, ROOMY), 0);
  assert.equal(nextJobIndex([job(50, 501), job(500, 501)], running, 0, ROOMY), -1);
  assert.equal(nextJobIndex([job(50, 4000)], [], 0, ROOMY), 0);
});

await test("a later job runs ahead of a waiting head only when it ends before the head can start", () => {
  const running = [activeJob(job(100, 3000), 0)];
  const head = job(500, 3000);
  assert.equal(nextJobIndex([head, job(200, 1000)], running, 0, ROOMY), -1);
  assert.equal(nextJobIndex([head, job(200, 1000), job(100, 1000)], running, 0, ROOMY), 2);
  assert.equal(nextJobIndex([head, job(50, 1001)], running, 0, ROOMY), -1);
});

await test("a job past its estimate is expected to end within a quarter of its estimate, at least a minute", () => {
  const overrun = activeJob(job(400, 3000), 0);
  assert.equal(expectedEnd(overrun, 50), 400);
  assert.equal(expectedEnd(overrun, 450), 550);
  assert.equal(expectedEnd(activeJob(job(100, 3000), 0), 150), 210);
  const head = job(500, 3000);
  assert.equal(nextJobIndex([head, job(90, 1000)], [overrun], 450, ROOMY), 1);
  assert.equal(nextJobIndex([head, job(120, 1000)], [overrun], 450, ROOMY), -1);
});

await test("a job larger than the whole budget runs alone and is never started beside another", () => {
  const huge = job(300, 5000);
  assert.ok(runsAlone(huge, ROOMY));
  assert.ok(!runsAlone(job(300, 4000), ROOMY));
  const running = [activeJob(job(100, 500), 0)];
  assert.equal(nextJobIndex([huge], running, 0, ROOMY), -1);
  assert.equal(nextJobIndex([huge], [], 0, ROOMY), 0);
  assert.equal(nextJobIndex([huge, job(50, 500)], running, 0, ROOMY), 1);
  assert.equal(nextJobIndex([job(500, 3000), huge], [activeJob(job(100, 2000), 0)], 0, ROOMY), -1);
});

await test("an exclusive job starts only on an idle pool and nothing starts beside it", () => {
  const timed = exclusiveJob(300, 500);
  assert.ok(runsAlone(timed, ROOMY));
  const running = [activeJob(job(100, 500), 0)];
  assert.equal(nextJobIndex([timed], running, 0, ROOMY), -1);
  assert.equal(nextJobIndex([timed], [], 0, ROOMY), 0);
  assert.equal(nextJobIndex([timed, job(50, 500)], running, 0, ROOMY), 1);
  assert.equal(nextJobIndex([timed, job(150, 500)], running, 0, ROOMY), -1);
  assert.equal(nextJobIndex([job(50, 500)], [activeJob(timed, 0)], 0, ROOMY), -1);
  assert.equal(simulatedSeconds([job(100, 500), job(100, 500), exclusiveJob(100, 500)], ROOMY), 200);
});

await test("load jobs start beside each other, never beside an ordinary job or a job that runs alone", () => {
  const load = loadJob(300, 1000);
  assert.ok(!runsAlone(load, ROOMY));
  assert.equal(nextJobIndex([load], [activeJob(load, 0), activeJob(load, 0)], 5, ROOMY), 0);
  assert.equal(nextJobIndex([loadJob(300, 2001)], [activeJob(load, 0), activeJob(load, 0)], 5, ROOMY), -1);
  assert.equal(nextJobIndex([load], [activeJob(job(100, 500), 0)], 0, ROOMY), -1);
  assert.equal(nextJobIndex([job(50, 500)], [activeJob(load, 0)], 0, ROOMY), -1);
  assert.equal(nextJobIndex([load], [activeJob(exclusiveJob(100, 500), 0)], 0, ROOMY), -1);
  assert.equal(nextJobIndex([exclusiveJob(50, 500)], [activeJob(load, 0)], 0, ROOMY), -1);
  assert.equal(nextJobIndex([load, job(100, 500)], [activeJob(job(100, 500), 0)], 0, ROOMY), 1);
});

await test("load jobs run together before the jobs that run alone, whatever their length", () => {
  const jobs = [exclusiveJob(400, 1000), loadJob(300, 1000), exclusiveJob(200, 1000), loadJob(310, 1000), loadJob(300, 1000)];
  assert.deepEqual(startOrder(jobs).map((entry) => entry.estimateSeconds), [310, 300, 300, 400, 200]);
  assert.equal(simulatedSeconds(jobs, ROOMY), 310 + 400 + 200);
  assert.equal(simulatedSeconds(jobs, { ...ROOMY, memoryBudgetMb: 2000 }), 600 + 400 + 200);
});

await test("the simulated time follows lanes, memory, and runs-alone jobs", () => {
  const jobs = [job(100, 1000), job(300, 1000), job(200, 1000)];
  assert.deepEqual(startOrder(jobs).map((entry) => entry.estimateSeconds), [300, 200, 100]);
  assert.equal(simulatedSeconds(jobs, { lanes: 2, memoryBudgetMb: 4000, cpus: 4 }), 300);
  assert.equal(simulatedSeconds(jobs, { lanes: 1, memoryBudgetMb: 4000, cpus: 2 }), 600);
  assert.equal(simulatedSeconds(jobs, { lanes: 3, memoryBudgetMb: 2000, cpus: 6 }), 300);
  assert.equal(simulatedSeconds([job(100, 3000), job(100, 3000)], ROOMY), 200);
  assert.equal(simulatedSeconds([job(100, 9000), job(100, 500), job(100, 500)], ROOMY), 200);
  assert.equal(simulatedSeconds([], ROOMY), 0);
});

await test("a lane's jobs share the Docker CPUs evenly and a job that runs alone gets them all", () => {
  const capacity: Capacity = { lanes: 4, memoryBudgetMb: 4000, cpus: 10 };
  assert.equal(jobCpus(job(100, 1000), capacity), 2);
  assert.equal(jobCpus(exclusiveJob(100, 1000), capacity), 10);
  assert.equal(jobCpus(loadJob(100, 1000), capacity), 2);
  assert.equal(jobCpus(job(100, 5000), capacity), 10);
  assert.equal(jobCpus(job(100, 1000), { lanes: 5, memoryBudgetMb: 4000, cpus: 4 }), 1);
});
