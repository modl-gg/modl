import { readFileSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";
import { REPO_ROOT } from "./paths";

export const MOD_LOADERS = ["fabric", "neoforge", "forge"] as const;

export type ModLoaderId = (typeof MOD_LOADERS)[number];

export type ForgeFamilyLoader = Exclude<ModLoaderId, "fabric">;

function isForgeFamilyLoader(loader: ModLoaderId): loader is ForgeFamilyLoader {
  return loader !== "fabric";
}

export const FORGE_FAMILY_LOADERS: readonly ForgeFamilyLoader[] = MOD_LOADERS.filter(isForgeFamilyLoader);

export const MOD_LOADER_NAMES = { fabric: "Fabric", neoforge: "NeoForge", forge: "Forge" } as const satisfies Record<ModLoaderId, string>;

interface ProxyForwardingMods {
  installed: string;
  detected: readonly string[];
}

export const PROXY_FORWARDING_MODS: Readonly<Record<ModLoaderId, ProxyForwardingMods>> = {
  fabric: { installed: "FabricProxy-Lite", detected: ["FabricProxy-Lite"] },
  neoforge: { installed: "Proxy-Compatible-Forge", detected: ["Proxy-Compatible-Forge", "NeoVelocity"] },
  forge: { installed: "Proxy-Compatible-Forge", detected: ["Proxy-Compatible-Forge"] },
};

const PLATFORMS_DIRECTORY = join(REPO_ROOT, "minecraft", "platforms");
export const MOD_TARGETS_SCHEMA_FILE = join(PLATFORMS_DIRECTORY, "targets.schema.json");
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

const proxyForwardingSchema = z.discriminatedUnion("support", [
  z.strictObject({ support: z.literal("supported") }),
  z.strictObject({ support: z.literal("unavailable"), reason: z.string().min(1) }),
]);

export const modTargetsSchema = z.strictObject({
  targets: z
    .array(
      z.strictObject({
        minecraft: z.string().regex(RELEASE),
        java: z.number().int().min(OLDEST_TARGET_JAVA).max(NEWEST_TARGET_JAVA),
        packetEvents: packetEventsSchema,
        proxyForwarding: proxyForwardingSchema,
      }),
    )
    .min(1),
});

export type ModTarget = z.infer<typeof modTargetsSchema>["targets"][number];

export type ModLineName = `${ModLoaderId}-${string}`;

export function compareReleases(left: string, right: string): number {
  const a = left.split(".").map(Number);
  const b = right.split(".").map(Number);
  for (let index = 0; index < Math.max(a.length, b.length); index += 1) {
    const difference = (a[index] ?? 0) - (b[index] ?? 0);
    if (difference !== 0) return difference;
  }
  return 0;
}

export function modTargetsFile(loader: ModLoaderId): string {
  return join(PLATFORMS_DIRECTORY, loader, "targets.json");
}

function readModTargets(loader: ModLoaderId): readonly ModTarget[] {
  const file = modTargetsFile(loader);
  const content: unknown = JSON.parse(readFileSync(file, "utf8"));
  const parsed = modTargetsSchema.safeParse(content);
  if (!parsed.success) throw new Error(`${file} does not match ${MOD_TARGETS_SCHEMA_FILE}: ${parsed.error.message}`);
  return parsed.data.targets;
}

export const MOD_TARGETS: Readonly<Record<ModLoaderId, readonly ModTarget[]>> = {
  fabric: readModTargets("fabric"),
  neoforge: readModTargets("neoforge"),
  forge: readModTargets("forge"),
};

export function modLineName<L extends ModLoaderId>(loader: L, target: ModTarget): `${L}-${string}` {
  return `${loader}-${target.minecraft}`;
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
    throw new Error(`${MOD_TARGETS_SCHEMA_FILE}: the harness reads PacketEvents ranges as space-separated >=, <=, >, <, or = comparators of plain releases, not '${range}'`);
  }
  return COMPARATORS[operator](compareReleases(version, bound));
}

export function versionInRange(version: string, range: string): boolean {
  if (!RELEASE.test(version)) throw new Error(`PacketEvents ${version} is not a plain release, so the harness cannot compare it with the mod targets`);
  return range.trim().split(/\s+/).every((comparator) => satisfiesComparator(version, comparator, range));
}

export function packetEventsMissing(target: ModTarget, packetEventsVersion: string): string | null {
  switch (target.packetEvents.support) {
    case "supported":
      return null;
    case "unavailable":
      return target.packetEvents.reason;
    case "broken":
      return versionInRange(packetEventsVersion, target.packetEvents.breaks) ? target.packetEvents.reason : null;
  }
}

export function proxyForwardingMissing(target: ModTarget): string | null {
  switch (target.proxyForwarding.support) {
    case "supported":
      return null;
    case "unavailable":
      return target.proxyForwarding.reason;
  }
}
