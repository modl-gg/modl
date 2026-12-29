import type { Isolation } from "../scenarios/framework/framework";

export interface Capacity {
  lanes: number;
  memoryBudgetMb: number;
  cpus: number;
}

export interface SchedulableJob {
  estimateSeconds: number;
  memoryMb: number;
  exclusive: Isolation | null;
}

export interface ActiveJob {
  memoryMb: number;
  endsAt: number;
  estimateSeconds: number;
  exclusive: Isolation | null;
}

const OVERRUN_GRACE_SECONDS = 60;
const OVERRUN_SHARE = 0.25;

export function startOrder<T extends SchedulableJob>(jobs: readonly T[]): T[] {
  const load = (job: T) => Number(job.exclusive === "load");
  return [...jobs].sort((left, right) => load(right) - load(left) || right.estimateSeconds - left.estimateSeconds);
}

export function activeJob(job: SchedulableJob, startsAt: number): ActiveJob {
  return { memoryMb: job.memoryMb, endsAt: startsAt + job.estimateSeconds, estimateSeconds: job.estimateSeconds, exclusive: job.exclusive };
}

export function expectedEnd(entry: ActiveJob, now: number): number {
  return entry.endsAt > now ? entry.endsAt : now + Math.max(OVERRUN_GRACE_SECONDS, entry.estimateSeconds * OVERRUN_SHARE);
}

export function runsAlone(job: SchedulableJob, capacity: Capacity): boolean {
  return job.exclusive === "alone" || job.memoryMb > capacity.memoryBudgetMb;
}

export function jobCpus(job: SchedulableJob, capacity: Capacity): number {
  return runsAlone(job, capacity) ? capacity.cpus : Math.max(1, Math.floor(capacity.cpus / capacity.lanes));
}

function usedMemory(active: readonly ActiveJob[]): number {
  return active.reduce((sum, entry) => sum + entry.memoryMb, 0);
}

function mayShare(job: SchedulableJob, active: readonly ActiveJob[], capacity: Capacity): boolean {
  return !runsAlone(job, capacity) && active.every((entry) => entry.exclusive === job.exclusive);
}

function headStartsAt(head: SchedulableJob, active: readonly ActiveJob[], now: number, capacity: Capacity): number {
  if (!mayShare(head, active, capacity)) return Math.max(now, ...active.map((entry) => expectedEnd(entry, now)));
  let usedMb = usedMemory(active);
  for (const entry of [...active].sort((left, right) => expectedEnd(left, now) - expectedEnd(right, now))) {
    usedMb -= entry.memoryMb;
    if (usedMb + head.memoryMb <= capacity.memoryBudgetMb || usedMb === 0) return expectedEnd(entry, now);
  }
  return now;
}

export function nextJobIndex(pending: readonly SchedulableJob[], active: readonly ActiveJob[], now: number, capacity: Capacity): number {
  const head = pending.at(0);
  if (head === undefined) return -1;
  if (active.length === 0) return 0;
  const usedMb = usedMemory(active);
  const mayStart = (job: SchedulableJob) => mayShare(job, active, capacity) && usedMb + job.memoryMb <= capacity.memoryBudgetMb;
  if (mayStart(head)) return 0;
  const headStart = headStartsAt(head, active, now, capacity);
  return pending.findIndex((job) => mayStart(job) && now + job.estimateSeconds <= headStart);
}

export function simulatedSeconds(jobs: readonly SchedulableJob[], capacity: Capacity): number {
  const pending = startOrder(jobs);
  let active: ActiveJob[] = [];
  let now = 0;
  while (pending.length > 0 || active.length > 0) {
    while (active.length < capacity.lanes) {
      const index = nextJobIndex(pending, active, now, capacity);
      const [job] = index < 0 ? [] : pending.splice(index, 1);
      if (job === undefined) break;
      active.push(activeJob(job, now));
    }
    now = Math.min(...active.map((entry) => entry.endsAt));
    active = active.filter((entry) => entry.endsAt > now);
  }
  return now;
}
