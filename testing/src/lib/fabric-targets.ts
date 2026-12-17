import { readFileSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";
import { REPO_ROOT } from "./paths";

const FABRIC_DIRECTORY = join(REPO_ROOT, "minecraft", "platforms", "fabric");
const FABRIC_TARGETS_FILE = join(FABRIC_DIRECTORY, "targets.json");
export const FABRIC_TARGETS_SCHEMA_FILE = join(FABRIC_DIRECTORY, "targets.schema.json");
const RELEASE = /^\d+(\.\d+)+$/;
const PACKETEVENTS_RANGE = /^(>=|<=|>|<|=)?\d+(\.\d+)*( (>=|<=|>|<|=)?\d+(\.\d+)*)*$/;
const VISIBLE_TEXT = /\S/;
const OLDEST_TARGET_JAVA = 17;
const NEWEST_TARGET_JAVA = 99;

const packetEventsSchema = z.discriminatedUnion("support", [
  z.strictObject({ support: z.literal("supported") }),
  z.strictObject({ support: z.literal("unavailable"), reason: z.string().min(1).regex(VISIBLE_TEXT) }),
  z.strictObject({ support: z.literal("broken"), breaks: z.string().regex(PACKETEVENTS_RANGE), reason: z.string().min(1).regex(VISIBLE_TEXT) }),
]);

export const fabricTargetsSchema = z.strictObject({
  targets: z
    .array(
      z.strictObject({
        minecraft: z.string().regex(RELEASE),
        java: z.number().int().min(OLDEST_TARGET_JAVA).max(NEWEST_TARGET_JAVA),
        packetEvents: packetEventsSchema,
      }),
    )
    .min(1),
});

export type FabricTarget = z.infer<typeof fabricTargetsSchema>["targets"][number];

export type FabricLineName = `fabric-${string}`;

export function compareReleases(left: string, right: string): number {
  const a = left.split(".").map(Number);
  const b = right.split(".").map(Number);
  for (let index = 0; index < Math.max(a.length, b.length); index += 1) {
    const difference = (a[index] ?? 0) - (b[index] ?? 0);
    if (difference !== 0) return difference;
  }
  return 0;
}

function readFabricTargets(): readonly FabricTarget[] {
  const content: unknown = JSON.parse(readFileSync(FABRIC_TARGETS_FILE, "utf8"));
  const parsed = fabricTargetsSchema.safeParse(content);
  if (!parsed.success) throw new Error(`${FABRIC_TARGETS_FILE} does not match ${FABRIC_TARGETS_SCHEMA_FILE}: ${parsed.error.message}`);
  return parsed.data.targets;
}

export const FABRIC_TARGETS: readonly FabricTarget[] = readFabricTargets();

export function fabricLineName(target: FabricTarget): FabricLineName {
  return `fabric-${target.minecraft}`;
}

const RANGE_COMPARATOR = /^(>=|<=|>|<|=)?(\d+(?:\.\d+)*)$/;

const COMPARATORS = {
  ">=": (order: number) => order >= 0,
  "<=": (order: number) => order <= 0,
  ">": (order: number) => order > 0,
  "<": (order: number) => order < 0,
  "=": (order: number) => order === 0,
} as const satisfies Record<string, (order: number) => boolean>;

type ComparatorOperator = keyof typeof COMPARATORS;

function isComparatorOperator(value: string): value is ComparatorOperator {
  return Object.hasOwn(COMPARATORS, value);
}

function satisfiesComparator(version: string, comparator: string, range: string): boolean {
  const match = RANGE_COMPARATOR.exec(comparator);
  const operator = match?.[1] ?? "=";
  const bound = match?.[2];
  if (bound === undefined || !isComparatorOperator(operator)) {
    throw new Error(`${FABRIC_TARGETS_FILE}: the harness reads PacketEvents ranges as space-separated >=, <=, >, <, or = comparators of plain releases, not '${range}'`);
  }
  return COMPARATORS[operator](compareReleases(version, bound));
}

export function versionInRange(version: string, range: string): boolean {
  if (!RELEASE.test(version)) throw new Error(`PacketEvents ${version} is not a plain release, so the harness cannot compare it with ${FABRIC_TARGETS_FILE}`);
  return range.trim().split(/\s+/).every((comparator) => satisfiesComparator(version, comparator, range));
}

export function packetEventsMissing(target: FabricTarget, packetEventsVersion: string): string | null {
  switch (target.packetEvents.support) {
    case "supported":
      return null;
    case "unavailable":
      return target.packetEvents.reason;
    case "broken":
      return versionInRange(packetEventsVersion, target.packetEvents.breaks) ? target.packetEvents.reason : null;
  }
}
