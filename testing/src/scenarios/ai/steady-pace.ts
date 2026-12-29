import { sleep } from "../../lib/util";

export interface Pace {
  perSecond: number;
  durationMs: number;
  maxCatchUpMs: number;
}

export function dueAtMs(index: number, pace: Pace): number {
  return index * 1000 / pace.perSecond;
}

export function nextOnPace(index: number, elapsedMs: number, pace: Pace): number {
  const oldestCaughtUp = Math.ceil((elapsedMs - pace.maxCatchUpMs) * pace.perSecond / 1000);
  return Math.max(index, oldestCaughtUp);
}

export function achievedPerSecond(count: number, elapsedMs: number, pace: Pace): number {
  return count * 1000 / Math.max(elapsedMs, pace.durationMs);
}

export async function* steadyPace(pace: Pace): AsyncGenerator<number> {
  const started = Date.now();
  let index = 0;
  while (dueAtMs(index, pace) < pace.durationMs) {
    const early = dueAtMs(index, pace) - (Date.now() - started);
    if (early > 0) await sleep(early);
    yield index;
    index = nextOnPace(index + 1, Date.now() - started, pace);
  }
}
