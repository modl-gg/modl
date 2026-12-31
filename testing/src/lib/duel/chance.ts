export type Random = () => number;

export type Range = readonly [least: number, most: number];

export function between(random: Random, [least, most]: Range): number {
  return least + (most - least) * random();
}

export function ticksBetween(random: Random, range: Range): number {
  return Math.round(between(random, range));
}

const KEPT_PER_TICK = 0.93;
const NUDGE = Math.sqrt(1 - KEPT_PER_TICK ** 2) * Math.sqrt(3);

export class Drift {
  private value = 0;
  private readonly size: number;
  private readonly random: Random;

  constructor(size: number, random: Random) {
    this.size = size;
    this.random = random;
  }

  step(): number {
    this.value = this.value * KEPT_PER_TICK + (this.random() * 2 - 1) * NUDGE;
    return this.value * this.size;
  }
}
