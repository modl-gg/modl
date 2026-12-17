import { readFileSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";
import { ARTIFACTS, isArtifactId, type ArtifactId } from "../lib/artifacts";
import { HARNESS_ROOT } from "../lib/paths";
import { LINE_NAMES, TOPOLOGY_NAMES, type LineName, type TopologyName } from "../lib/state";
import { errorMessage } from "../lib/util";
import type { ScenarioReport } from "./framework";

export const KNOWN_BREAKAGES_FILE = join(HARNESS_ROOT, "known-breakages.json");

interface ArtifactBinding {
  artifact: ArtifactId;
  version: string;
}

const BINDINGS = z.record(z.string(), z.string().min(1)).transform((pins, context) => {
  const bindings: ArtifactBinding[] = [];
  for (const [artifact, version] of Object.entries(pins)) {
    if (isArtifactId(artifact)) bindings.push({ artifact, version });
    else context.addIssue({ code: "custom", message: `pins names '${artifact}', which is not an artifact of src/lib/artifacts.ts` });
  }
  if (bindings.length === 0) context.addIssue({ code: "custom", message: "pins must bind the entry to at least one artifact" });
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

const ENTRY = z.strictObject({
  id: z.string().regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/),
  scenarios: z.array(z.string().min(1)).min(1),
  topologies: z.array(z.enum(TOPOLOGY_NAMES)).min(1),
  lines: z.array(z.enum(LINE_NAMES)).min(1),
  pins: BINDINGS,
  symptom: SYMPTOM,
  upstream: z.string().min(1),
  since: z.iso.date(),
});

const REGISTRY = z.array(ENTRY).superRefine((entries, context) => {
  const ids = entries.map((entry) => entry.id);
  const repeated = ids.filter((id, index) => ids.indexOf(id) !== index);
  if (repeated.length > 0) context.addIssue({ code: "custom", message: `ids must be unique: ${[...new Set(repeated)].join(", ")}` });
});

export type KnownBreakage = z.output<typeof ENTRY>;

export type Judgement =
  | { kind: "as-run"; status: ScenarioReport["status"]; reason: string | undefined }
  | { kind: "known-broken"; status: "known-broken"; reason: string | undefined; breakage: KnownBreakage }
  | { kind: "breakage-gone"; status: "failed"; reason: string; breakage: KnownBreakage };

export type JudgedStatus = Judgement["status"];

export type PinnedVersion = (artifact: ArtifactId) => string;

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
      return first.status === "failed" && retry.status === "inconclusive" ? { judgement: first, decidedBy: "first" } : { judgement: retry, decidedBy: "retry" };
    case "breakage-gone":
      return { judgement: retry, decidedBy: "retry" };
    case "known-broken": {
      const reason = `${first.reason ?? "the first attempt failed"}; the retry then failed with known breakage ${retry.breakage.id}`;
      return { judgement: { kind: "as-run", status: "failed", reason }, decidedBy: "first" };
    }
  }
}

const HARNESS_PINS: PinnedVersion = (artifact) => ARTIFACTS[artifact].version;

function failureEvidence(report: ScenarioReport): string[] {
  const failingStep = report.steps.findLast((step) => !step.ok);
  const problems = failingStep?.consoleProblems ?? [];
  return [
    ...(report.reason === undefined ? [] : [report.reason]),
    ...(failingStep?.error === undefined ? [] : [failingStep.error]),
    ...problems.flatMap((problem) => [problem.message, ...problem.trace]),
  ];
}

export class KnownBreakages {
  private readonly entries: readonly KnownBreakage[];
  private readonly pinnedVersion: PinnedVersion;

  private constructor(entries: readonly KnownBreakage[], pinnedVersion: PinnedVersion) {
    this.entries = entries;
    this.pinnedVersion = pinnedVersion;
  }

  static parse(raw: unknown, scenarioNames: readonly string[], pinnedVersion: PinnedVersion = HARNESS_PINS): KnownBreakages {
    const parsed = REGISTRY.safeParse(raw);
    if (!parsed.success) throw new Error(`${KNOWN_BREAKAGES_FILE} is invalid: ${z.prettifyError(parsed.error)}`);
    const unknown = parsed.data.flatMap((entry) => entry.scenarios.filter((name) => !scenarioNames.includes(name)).map((name) => `${entry.id} names the scenario ${name}`));
    if (unknown.length > 0) throw new Error(`${KNOWN_BREAKAGES_FILE} names scenarios that do not exist: ${unknown.join("; ")}`);
    return new KnownBreakages(parsed.data, pinnedVersion);
  }

  static load(scenarioNames: readonly string[]): KnownBreakages {
    const raw: unknown = JSON.parse(readFileSync(KNOWN_BREAKAGES_FILE, "utf8"));
    return KnownBreakages.parse(raw, scenarioNames);
  }

  all(): readonly KnownBreakage[] {
    return this.entries;
  }

  inForce(scenario: string, topology: TopologyName, line: LineName): KnownBreakage[] {
    return this.entries.filter(
      (entry) =>
        entry.scenarios.includes(scenario) &&
        entry.topologies.includes(topology) &&
        entry.lines.includes(line) &&
        entry.pins.every((pin) => this.pinnedVersion(pin.artifact) === pin.version),
    );
  }

  judge(report: ScenarioReport): Judgement {
    const asRun: Judgement = { kind: "as-run", status: report.status, reason: report.reason };
    const inForce = this.inForce(report.scenario, report.topology, report.line);
    switch (report.status) {
      case "skipped":
      case "inconclusive":
        return asRun;
      case "passed": {
        const gone = inForce.at(0);
        if (gone === undefined) return asRun;
        return { kind: "breakage-gone", status: "failed", reason: `known breakage ${gone.id} no longer happens; remove it from known-breakages.json`, breakage: gone };
      }
      case "failed": {
        const evidence = failureEvidence(report);
        const matched = inForce.find((entry) => evidence.some((text) => entry.symptom.test(text)));
        return matched === undefined ? asRun : { kind: "known-broken", status: "known-broken", reason: report.reason, breakage: matched };
      }
    }
  }
}
