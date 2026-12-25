import { readFileSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";
import { ARTIFACTS, isArtifactId, type ArtifactId } from "../lib/artifacts";
import { lineOf, type LineChoice } from "../lib/lines";
import { HARNESS_ROOT } from "../lib/paths";
import { isLineName, LINE_NAMES, TOPOLOGY_NAMES, type LineName, type TopologyName } from "../lib/state";
import { errorMessage } from "../lib/util";
import type { ScenarioReport, StepRecord } from "./framework";
import { problemText, type KnownJoinRace, type KnownOccurrence } from "./join-race";

export const KNOWN_BREAKAGES_FILE = join(HARNESS_ROOT, "known-breakages.json");

const SERVER_PIN_PREFIX = "server:";

export type PinKey = { kind: "artifact"; artifact: ArtifactId } | { kind: "server"; line: LineName };

interface PinBinding {
  key: PinKey;
  version: string;
}

function pinKey(value: string): PinKey | null {
  if (isArtifactId(value)) return { kind: "artifact", artifact: value };
  const line = value.startsWith(SERVER_PIN_PREFIX) ? value.slice(SERVER_PIN_PREFIX.length) : null;
  return line !== null && isLineName(line) ? { kind: "server", line } : null;
}

export function pinName(key: PinKey): string {
  switch (key.kind) {
    case "artifact":
      return key.artifact;
    case "server":
      return `${SERVER_PIN_PREFIX}${key.line}`;
  }
}

const BINDINGS = z.record(z.string(), z.string().min(1)).transform((pins, context) => {
  const bindings: PinBinding[] = [];
  for (const [name, version] of Object.entries(pins)) {
    const key = pinKey(name);
    if (key !== null) bindings.push({ key, version });
    else context.addIssue({ code: "custom", message: `pins names '${name}', which is neither an artifact of src/lib/artifacts.ts nor server:<line>` });
  }
  if (bindings.length === 0) context.addIssue({ code: "custom", message: "pins must bind the entry to at least one artifact or server build" });
  return bindings;
});

const SYMPTOM = z.string().min(1).transform((source, context) => {
  try {
    return new RegExp(source);
  } catch (error) {
    context.addIssue({ code: "custom", message: `symptom is not a regular expression: ${errorMessage(error)}` });
    return z.NEVER;
  }
});

const EFFECT = z
  .discriminatedUnion("kind", [z.strictObject({ kind: z.literal("failure") }), z.strictObject({ kind: z.literal("join-race"), retries: z.number().int().min(1).max(10), console: SYMPTOM })])
  .default({ kind: "failure" });

const ENTRY = z.strictObject({
  id: z.string().regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/),
  scenarios: z.union([z.literal("all"), z.array(z.string().min(1)).min(1)]),
  topologies: z.array(z.enum(TOPOLOGY_NAMES)).min(1),
  lines: z.array(z.enum(LINE_NAMES)).min(1),
  pins: BINDINGS,
  symptom: SYMPTOM,
  upstream: z.string().min(1),
  since: z.iso.date(),
  effect: EFFECT,
});

const REGISTRY = z.array(ENTRY).superRefine((entries, context) => {
  const ids = entries.map((entry) => entry.id);
  const repeated = ids.filter((id, index) => ids.indexOf(id) !== index);
  if (repeated.length > 0) context.addIssue({ code: "custom", message: `ids must be unique: ${[...new Set(repeated)].join(", ")}` });
  for (const entry of entries) {
    if (entry.scenarios === "all" && entry.effect.kind !== "join-race") context.addIssue({ code: "custom", message: `${entry.id} covers all scenarios, which only a join-race entry may` });
  }
  const races = entries.filter((entry) => entry.effect.kind === "join-race");
  for (const [index, race] of races.entries()) {
    const overlap = races.slice(index + 1).find((other) => overlaps(race, other));
    if (overlap !== undefined) context.addIssue({ code: "custom", message: `the join races ${race.id} and ${overlap.id} cover the same scenario, topology, and line` });
  }
});

function overlaps(left: z.output<typeof ENTRY>, right: z.output<typeof ENTRY>): boolean {
  const scenarios = left.scenarios === "all" || right.scenarios === "all" || left.scenarios.some((name) => right.scenarios.includes(name));
  return scenarios && left.topologies.some((topology) => right.topologies.includes(topology)) && left.lines.some((line) => right.lines.includes(line));
}

export type KnownBreakage = z.output<typeof ENTRY>;

export type Judgement =
  | { kind: "as-run"; status: ScenarioReport["status"]; reason: string | undefined }
  | { kind: "known-race"; status: "passed"; reason: string; breakage: KnownBreakage; occurrences: number }
  | { kind: "known-broken"; status: "known-broken"; reason: string | undefined; breakage: KnownBreakage }
  | { kind: "breakage-gone"; status: "failed"; reason: string; breakage: KnownBreakage };

export type JudgedStatus = Judgement["status"];

export type PinnedVersion = (key: PinKey, run?: LineChoice) => string;

export function worthRetrying(judgement: Judgement): boolean {
  return judgement.kind === "as-run" && (judgement.status === "failed" || judgement.status === "inconclusive");
}

export interface SettledRetry {
  judgement: Judgement;
  decidedBy: "first" | "retry";
}

export function settleRetry(first: Judgement, retry: Judgement): SettledRetry {
  switch (retry.kind) {
    case "as-run":
      return retry.status === "skipped" || (first.status === "failed" && retry.status === "inconclusive")
        ? { judgement: first, decidedBy: "first" }
        : { judgement: retry, decidedBy: "retry" };
    case "known-race":
    case "breakage-gone":
      return { judgement: retry, decidedBy: "retry" };
    case "known-broken": {
      if (first.status === "inconclusive") return { judgement: first, decidedBy: "first" };
      const reason = `${first.reason ?? "the first attempt failed"}; the retry then failed with known breakage ${retry.breakage.id}`;
      return { judgement: { kind: "as-run", status: "failed", reason }, decidedBy: "first" };
    }
  }
}

function harnessPin(key: PinKey, run?: LineChoice): string {
  switch (key.kind) {
    case "artifact":
      return ARTIFACTS[key.artifact].version;
    case "server":
      return lineOf(run?.line === key.line ? run : { line: key.line }).paper.buildPin;
  }
}

export const HARNESS_PINS: PinnedVersion = harnessPin;

function showsBreakage(entry: KnownBreakage, evidence: readonly string[], serverEvidence: readonly string[]): boolean {
  if (!evidence.some((text) => entry.symptom.test(text))) return false;
  switch (entry.effect.kind) {
    case "failure":
      return true;
    case "join-race": {
      const signature = entry.effect.console;
      return serverEvidence.some((text) => signature.test(text));
    }
  }
}

function failingStep(report: ScenarioReport): StepRecord | undefined {
  return report.steps.findLast((step) => !step.ok);
}

function failureEvidence(report: ScenarioReport): string[] {
  const failing = failingStep(report);
  const problems = failing?.consoleProblems ?? [];
  return [
    ...(report.reason === undefined ? [] : [report.reason]),
    ...(failing?.error === undefined ? [] : [failing.error]),
    ...problems.flatMap((problem) => [problem.message, ...problem.trace]),
  ];
}

export class KnownBreakages {
  private readonly entries: readonly KnownBreakage[];
  private readonly pinnedVersion: PinnedVersion;

  private readonly run: LineChoice | undefined;

  private constructor(entries: readonly KnownBreakage[], pinnedVersion: PinnedVersion, run?: LineChoice) {
    this.entries = entries;
    this.pinnedVersion = pinnedVersion;
    this.run = run;
  }

  static parse(raw: unknown, scenarioNames: readonly string[], pinnedVersion: PinnedVersion = HARNESS_PINS): KnownBreakages {
    const parsed = REGISTRY.safeParse(raw);
    if (!parsed.success) throw new Error(`${KNOWN_BREAKAGES_FILE} is invalid: ${z.prettifyError(parsed.error)}`);
    const unknown = parsed.data.flatMap((entry) => (entry.scenarios === "all" ? [] : entry.scenarios).filter((name) => !scenarioNames.includes(name)).map((name) => `${entry.id} names the scenario ${name}`));
    if (unknown.length > 0) throw new Error(`${KNOWN_BREAKAGES_FILE} names scenarios that do not exist: ${unknown.join("; ")}`);
    return new KnownBreakages(parsed.data, pinnedVersion);
  }

  static load(scenarioNames: readonly string[]): KnownBreakages {
    const raw: unknown = JSON.parse(readFileSync(KNOWN_BREAKAGES_FILE, "utf8"));
    return KnownBreakages.parse(raw, scenarioNames);
  }

  forRun(run: LineChoice): KnownBreakages {
    return new KnownBreakages(this.entries, this.pinnedVersion, run);
  }

  all(): readonly KnownBreakage[] {
    return this.entries;
  }

  inForce(scenario: string, topology: TopologyName, line: LineName): KnownBreakage[] {
    return this.entries.filter(
      (entry) =>
        (entry.scenarios === "all" || entry.scenarios.includes(scenario)) &&
        entry.topologies.includes(topology) &&
        entry.lines.includes(line) &&
        entry.pins.every((pin) => this.pinnedVersion(pin.key, this.run) === pin.version),
    );
  }

  joinRace(scenario: string, topology: TopologyName, line: LineName, record: (occurrence: KnownOccurrence) => void): KnownJoinRace | null {
    const entry = this.inForce(scenario, topology, line).find((candidate) => candidate.effect.kind === "join-race");
    if (entry?.effect.kind !== "join-race") return null;
    const breakage = entry.id;
    const occurred = (detail: string): void => {
      record({ breakage, detail });
    };
    return { id: breakage, symptom: entry.symptom, console: entry.effect.console, upstream: entry.upstream, retries: entry.effect.retries, occurred };
  }

  judge(report: ScenarioReport): Judgement {
    const asRun: Judgement = { kind: "as-run", status: report.status, reason: report.reason };
    const inForce = this.inForce(report.scenario, report.topology, report.line);
    switch (report.status) {
      case "skipped":
      case "inconclusive":
        return asRun;
      case "passed": {
        const gone = inForce.find((entry) => entry.effect.kind === "failure");
        if (gone !== undefined) return { kind: "breakage-gone", status: "failed", reason: `known breakage ${gone.id} no longer happens; remove it from known-breakages.json`, breakage: gone };
        return this.occurredBreakage(report.knownOccurrences ?? [], inForce) ?? asRun;
      }
      case "failed": {
        const evidence = failureEvidence(report);
        const paired = failingStep(report)?.pairedRefusal;
        const serverEvidence = paired === undefined ? [] : [problemText(paired)];
        const matched = inForce.find((entry) => showsBreakage(entry, evidence, serverEvidence));
        return matched === undefined ? asRun : { kind: "known-broken", status: "known-broken", reason: report.reason, breakage: matched };
      }
    }
  }

  private occurredBreakage(occurrences: readonly KnownOccurrence[], inForce: readonly KnownBreakage[]): Judgement | undefined {
    const first = occurrences.at(0);
    const breakage = inForce.find((entry) => entry.id === first?.breakage);
    if (first === undefined || breakage === undefined) return undefined;
    const details = occurrences.map((occurrence) => occurrence.detail).join("; ");
    return { kind: "known-race", status: "passed", reason: `known breakage ${breakage.id} occurred ${String(occurrences.length)} time(s): ${details}`, breakage, occurrences: occurrences.length };
  }
}
