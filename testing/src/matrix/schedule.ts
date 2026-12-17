export interface Capacity {
  lanes: number;
  memoryBudgetMb: number;
  cpus: number;
}

export interface SchedulableJob {
  estimateSeconds: number;
  memoryMb: number;
  exclusive: boolean;
}

export interface ActiveJob {
  memoryMb: number;
  endsAt: number;
  estimateSeconds: number;
  exclusive: boolean;
}

const OVERRUN_GRACE_SECONDS = 60;
const OVERRUN_SHARE = 0.25;

export function longestFirst<T extends SchedulableJob>(jobs: readonly T[]): T[] {
  return [...jobs].sort((left, right) => right.estimateSeconds - left.estimateSeconds);
}

export function activeJob(job: SchedulableJob, startsAt: number): ActiveJob {
  return { memoryMb: job.memoryMb, endsAt: startsAt + job.estimateSeconds, estimateSeconds: job.estimateSeconds, exclusive: job.exclusive };
}

export function expectedEnd(entry: ActiveJob, now: number): number {
  return entry.endsAt > now ? entry.endsAt : now + Math.max(OVERRUN_GRACE_SECONDS, entry.estimateSeconds * OVERRUN_SHARE);
}

export function runsAlone(job: SchedulableJob, capacity: Capacity): boolean {
  return job.exclusive || job.memoryMb > capacity.memoryBudgetMb;
}

export function jobCpus(job: SchedulableJob, capacity: Capacity): number {
  return runsAlone(job, capacity) ? capacity.cpus : Math.max(1, Math.floor(capacity.cpus / capacity.lanes));
}

function usedMemory(active: readonly ActiveJob[]): number {
  return active.reduce((sum, entry) => sum + entry.memoryMb, 0);
}

function headStartsAt(head: SchedulableJob, active: readonly ActiveJob[], now: number, capacity: Capacity): number {
  if (runsAlone(head, capacity)) return Math.max(now, ...active.map((entry) => expectedEnd(entry, now)));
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
  if (active.some((entry) => entry.exclusive)) return -1;
  const usedMb = usedMemory(active);
  if (!runsAlone(head, capacity) && usedMb + head.memoryMb <= capacity.memoryBudgetMb) return 0;
  const headStart = headStartsAt(head, active, now, capacity);
  return pending.findIndex((job) => !runsAlone(job, capacity) && usedMb + job.memoryMb <= capacity.memoryBudgetMb && now + job.estimateSeconds <= headStart);
}

export function simulatedSeconds(jobs: readonly SchedulableJob[], capacity: Capacity): number {
  const pending = longestFirst(jobs);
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
