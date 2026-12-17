import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";
import { CACHE_DIR } from "./paths";
import { FABRIC_LINE_NAMES } from "./state";
import { writeJson } from "./util";

const TIMINGS_FILE = join(CACHE_DIR, "scenario-timings.json");
const DEFAULT_SCENARIO_SECONDS = 45;
const DEFAULT_BOOT_SECONDS = 90;
const WEIGHT_OF_LATEST = 0.5;
const BOOT_ENTRY = "boot";
const FABRIC_FAMILY = "fabric";
const TIMINGS = z.record(z.string(), z.number().nonnegative());

export interface TimingPlace {
  topology: string;
  line: string;
  variant: string | null;
}

function lineFamily(line: string): string {
  return FABRIC_LINE_NAMES.some((name) => name === line) ? FABRIC_FAMILY : line;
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
  private readonly seconds: Map<string, number>;

  private constructor(seconds: Map<string, number>) {
    this.seconds = seconds;
  }

  static load(): ScenarioTimings {
    if (!existsSync(TIMINGS_FILE)) return new ScenarioTimings(new Map());
    const parsed = TIMINGS.safeParse(JSON.parse(readFileSync(TIMINGS_FILE, "utf8")));
    return new ScenarioTimings(new Map(parsed.success ? Object.entries(parsed.data) : []));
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

  save(): void {
    writeJson(TIMINGS_FILE, Object.fromEntries([...this.seconds.entries()].sort(([left], [right]) => left.localeCompare(right))));
  }

  private estimate(entry: string, place: TimingPlace): number | null {
    const exact = this.seconds.get(entryKey(entry, place));
    if (exact !== undefined) return exact;
    const matching = (prefix: string) => average([...this.seconds.entries()].filter(([key]) => key.startsWith(prefix)).map(([, value]) => value));
    return matching(`${entry}|${placeTopology(place)}|`) ?? matching(`${entry}|${place.topology}|`) ?? matching(`${entry}|`);
  }

  private record(key: string, seconds: number): void {
    const previous = this.seconds.get(key);
    this.seconds.set(key, previous === undefined ? seconds : previous * (1 - WEIGHT_OF_LATEST) + seconds * WEIGHT_OF_LATEST);
  }
}
