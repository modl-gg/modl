import { existsSync, readdirSync } from "node:fs";
import { basename, join } from "node:path";
import { z } from "zod";
import { REPORT_RETENTION_MS } from "../lib/retention";
import { readJson, stageAndRename, writeJson, writeText } from "../lib/util";
import { SUITE_SUMMARY, type SuiteResult } from "../scenarios/framework/suite-summary";
import type { PlannedScenario } from "./plan";
import { jobsWithoutOutcome, markdown, type MatrixRun } from "./report";

const RUN_FILE = "summary.json";
const SUMMARY_FILE = "summary.md";
const CARRIED_FOR_MS = 3 * 24 * 60 * 60 * 1000;

const SAVED_JOB = z.object({
  job: z.object({ id: z.string() }),
  exitCode: z.number(),
  inputsUnchanged: z.boolean(),
  summary: SUITE_SUMMARY.nullable(),
});

const SAVED_RUN = z.object({
  startedAt: z.iso.datetime().transform((text) => new Date(text)),
  inputs: z.string().nullable(),
  plan: z.array(z.object({ id: z.string(), place: z.string(), scenarios: z.array(z.string()) })),
  jobs: z.array(SAVED_JOB),
});

type SavedJob = z.infer<typeof SAVED_JOB>;

export interface SavedRun extends z.infer<typeof SAVED_RUN> {
  name: string;
}

export interface CarriedPass {
  run: string;
  place: string;
  result: SuiteResult;
}

export interface FailedPlaces {
  places: PlannedScenario[];
  runs: string[];
  withoutResult: number;
}

type Verdict = { kind: "passed"; result: SuiteResult } | { kind: "known-broken" } | { kind: "unproven" } | { kind: "not-run" };

interface SavedVerdict {
  run: string;
  place: string;
  verdict: Verdict;
}

export function placeKey(planned: Pick<PlannedScenario, "scenario" | "place">): string {
  return `${planned.scenario} @ ${planned.place}`;
}

export function saveRun(directory: string, run: MatrixRun, inputs: string | null): string {
  writeJson(join(directory, RUN_FILE), {
    tiers: run.tiers,
    partial: run.partial,
    notCovered: run.notCovered,
    startedAt: run.startedAt.toISOString(),
    finished: run.finished,
    inputs,
    capacity: run.capacity,
    plannedSeconds: Math.round(run.plannedSeconds),
    plan: run.jobs.map(({ id, place, scenarios }) => ({ id, place, scenarios })),
    jobs: run.outcomes.map(({ job, lane, seconds, exitCode, timedOut, crash, inputsUnchanged, summary }) => ({ job, lane, seconds, exitCode, timedOut, crash, inputsUnchanged, summary })),
    carried: run.carried,
    notStarted: run.finished ? jobsWithoutOutcome(run).map((job) => job.id) : [],
  });
  const summary = join(directory, SUMMARY_FILE);
  stageAndRename(summary, (staged) => {
    writeText(staged, markdown(run, directory));
  });
  return summary;
}

export function loadSavedRuns(directory: string, now: number): SavedRun[] {
  if (!existsSync(directory)) return [];
  return readdirSync(directory)
    .flatMap((entry) => {
      const run = readJson(join(directory, entry, RUN_FILE), SAVED_RUN.nullable(), null);
      return run === null ? [] : [{ ...run, name: basename(entry) }];
    })
    .filter((run) => now - run.startedAt.getTime() <= REPORT_RETENTION_MS)
    .sort((left, right) => left.startedAt.getTime() - right.startedAt.getTime());
}

function provesItsResults(job: SavedJob, planned: readonly string[]): boolean {
  const { summary } = job;
  if (summary === null || !job.inputsUnchanged || summary.teardown?.clean !== true) return false;
  const failedWithoutReason = job.exitCode !== 0 && summary.ok;
  const failedOutsideItsScenarios = summary.results.some((result) => result.status === "failed" && !planned.includes(result.scenario));
  return !failedWithoutReason && !failedOutsideItsScenarios;
}

function verdictOf(job: SavedJob | undefined, planned: readonly string[], scenario: string): Verdict {
  if (job === undefined) return { kind: "not-run" };
  const result = job.summary?.results.find((candidate) => candidate.scenario === scenario);
  if (result === undefined || !provesItsResults(job, planned)) return { kind: "unproven" };
  switch (result.status) {
    case "passed":
      return { kind: "passed", result };
    case "known-broken":
      return { kind: "known-broken" };
    case "failed":
    case "skipped":
    case "inconclusive":
      return { kind: "unproven" };
  }
}

function verdictsOf(run: SavedRun): (SavedVerdict & { key: string })[] {
  return run.plan.flatMap(({ id, place, scenarios }) => {
    const job = run.jobs.find((candidate) => candidate.job.id === id);
    return scenarios.map((scenario) => ({ key: placeKey({ scenario, place }), run: run.name, place, verdict: verdictOf(job, scenarios, scenario) }));
  });
}

function newestVerdicts(runs: readonly SavedRun[], counts: (verdict: Verdict) => boolean): Map<string, SavedVerdict> {
  return new Map(runs.flatMap(verdictsOf).filter(({ verdict }) => counts(verdict)).map(({ key, ...saved }) => [key, saved]));
}

export function failedPlaces(planned: readonly PlannedScenario[], runs: readonly SavedRun[]): FailedPlaces {
  const verdicts = newestVerdicts(runs, () => true);
  const known = planned.flatMap((entry) => {
    const saved = verdicts.get(placeKey(entry));
    return saved === undefined ? [] : [{ entry, saved }];
  });
  const failed = known.filter(({ saved }) => saved.verdict.kind === "unproven" || saved.verdict.kind === "not-run");
  return {
    places: failed.map(({ entry }) => entry),
    runs: [...new Set(failed.map(({ saved }) => saved.run))].sort(),
    withoutResult: planned.length - known.length,
  };
}

export function carriedPasses(planned: readonly PlannedScenario[], runs: readonly SavedRun[], inputs: string | null, now: number): CarriedPass[] {
  if (inputs === null) return [];
  const sameInputs = runs.filter((run) => run.inputs === inputs && now - run.startedAt.getTime() <= CARRIED_FOR_MS);
  const verdicts = newestVerdicts(sameInputs, (verdict) => verdict.kind !== "not-run");
  return planned.flatMap((entry) => {
    const saved = verdicts.get(placeKey(entry));
    return saved?.verdict.kind === "passed" ? [{ run: saved.run, place: saved.place, result: saved.verdict.result }] : [];
  });
}
