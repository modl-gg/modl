import { join } from "node:path";
import { z } from "zod";
import { CACHE_DIR } from "../lib/paths";
import { MOD_LOADERS } from "../lib/server/mod-targets";
import { readJson, writeJson } from "../lib/util";

const TIMINGS_FILE = join(CACHE_DIR, "scenario-timings.json");
const DEFAULT_SCENARIO_SECONDS = 45;
const DEFAULT_BOOT_SECONDS = 90;
export const KEPT_SAMPLES = 5;
const BOOT_ENTRY = "boot";
const SECONDS = z.number().nonnegative();
const TIMINGS = z.record(z.string(), z.union([SECONDS.transform((value) => [value]), z.array(SECONDS).min(1)]));

type Samples = Readonly<Record<string, readonly number[]>>;

export interface TimingPlace {
  topology: string;
  line: string;
  variant: string | null;
}

function lineFamily(line: string): string {
  return MOD_LOADERS.find((loader) => line.startsWith(`${loader}-`)) ?? line;
}

function placeTopology(place: TimingPlace): string {
  return place.variant === null ? place.topology : `${place.topology}+${place.variant}`;
}

function entryKey(entry: string, place: TimingPlace): string {
  return `${entry}|${placeTopology(place)}|${lineFamily(place.line)}`;
}

function average(values: readonly number[]): number | null {
  return values.length === 0 ? null : values.reduce((total, value) => total + value, 0) / values.length;
}

export class ScenarioTimings {
  private readonly recorded: Map<string, readonly number[]>;

  private constructor(recorded: Map<string, readonly number[]>) {
    this.recorded = recorded;
  }

  static load(file = TIMINGS_FILE): ScenarioTimings {
    return new ScenarioTimings(new Map(Object.entries(readJson<Samples>(file, TIMINGS, {}))));
  }

  scenarioSeconds(scenario: string, place: TimingPlace): number {
    return this.estimate(scenario, place) ?? DEFAULT_SCENARIO_SECONDS;
  }

  bootSeconds(place: TimingPlace): number {
    return this.estimate(BOOT_ENTRY, place) ?? DEFAULT_BOOT_SECONDS;
  }

  recordScenario(scenario: string, place: TimingPlace, seconds: number): void {
    this.record(entryKey(scenario, place), seconds);
  }

  recordBoot(place: TimingPlace, seconds: number): void {
    this.record(entryKey(BOOT_ENTRY, place), seconds);
  }

  save(file = TIMINGS_FILE): void {
    writeJson(file, Object.fromEntries([...this.recorded.entries()].sort(([left], [right]) => left.localeCompare(right))));
  }

  private estimate(entry: string, place: TimingPlace): number | null {
    const exact = this.recorded.get(entryKey(entry, place));
    if (exact !== undefined) return Math.min(...exact);
    const matching = (prefix: string) => average([...this.recorded.entries()].filter(([key]) => key.startsWith(prefix)).map(([, samples]) => Math.min(...samples)));
    return matching(`${entry}|${placeTopology(place)}|`) ?? matching(`${entry}|${place.topology}|`) ?? matching(`${entry}|`);
  }

  private record(key: string, seconds: number): void {
    this.recorded.set(key, [...(this.recorded.get(key) ?? []), seconds].slice(-KEPT_SAMPLES));
  }
}
