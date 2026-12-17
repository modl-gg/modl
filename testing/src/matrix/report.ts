import { relative } from "node:path";
import { z } from "zod";
import { REPORTS_DIR } from "../lib/paths";
import type { MatrixJob, MatrixTier } from "./plan";
import type { Capacity } from "./schedule";

export const JOB_TIMEOUT_MS = 60 * 60_000;

const RESULT = z.object({
  scenario: z.string(),
  status: z.string(),
  seconds: z.number().optional(),
  reason: z.string().optional(),
  report: z.string().optional(),
  knownBreakage: z.object({ id: z.string(), upstream: z.string() }).optional(),
  firstAttempt: z.object({ seconds: z.number().optional(), reason: z.string().optional(), report: z.string().optional() }).optional(),
});

const SUMMARY = z.object({
  ok: z.boolean(),
  interrupted: z.string().nullable(),
  passed: z.number(),
  failed: z.number(),
  skipped: z.number(),
  flaky: z.number().default(0),
  knownBroken: z.number().default(0),
  results: z.array(RESULT),
});

export type JobSummary = z.infer<typeof SUMMARY>;
type JobResult = z.infer<typeof RESULT>;

export interface JobOutcome {
  job: MatrixJob;
  lane: number;
  seconds: number;
  exitCode: number;
  timedOut: boolean;
  summary: JobSummary | null;
  log: string | null;
  crash: string | null;
}

export function parseSummary(stdout: string): JobSummary | null {
  const start = stdout.startsWith("{") ? 0 : stdout.lastIndexOf("\n{") + 1;
  if (start < 0 || stdout.charAt(start) !== "{") return null;
  try {
    const raw: unknown = JSON.parse(stdout.slice(start));
    const parsed = SUMMARY.safeParse(raw);
    return parsed.success ? parsed.data : null;
  } catch {
    return null;
  }
}

export function jobFailed(outcome: JobOutcome): boolean {
  return outcome.exitCode !== 0 || outcome.timedOut || outcome.summary?.ok !== true;
}

export function stopReason(outcome: JobOutcome): string | null {
  if (outcome.crash !== null) return `the matrix could not run it: ${outcome.crash}`;
  if (outcome.timedOut) return `timed out after ${String(JOB_TIMEOUT_MS / 60_000)} min`;
  if (typeof outcome.summary?.interrupted === "string") return `interrupted (exit ${String(outcome.exitCode)})`;
  if (outcome.exitCode !== 0 && outcome.summary?.ok === true) return `exited ${String(outcome.exitCode)}`;
  return null;
}

export function outcomeCounts(summary: JobSummary): string {
  return `${String(summary.passed)} passed, ${String(summary.failed)} failed, ${String(summary.flaky)} flaky, ${String(summary.knownBroken)} known broken`;
}

export function minutes(seconds: number): string {
  return String(Math.round(seconds / 60));
}

function link(path: string | undefined): string {
  return path === undefined ? "" : ` ([report](${relative(REPORTS_DIR, path)}))`;
}

function logLink(outcome: JobOutcome): string {
  return outcome.log === null ? "" : `; see [its log](${relative(REPORTS_DIR, outcome.log)})`;
}

function resultsWith(outcomes: readonly JobOutcome[], keep: (result: JobResult) => boolean): { outcome: JobOutcome; result: JobResult }[] {
  return outcomes.flatMap((outcome) => (outcome.summary?.results ?? []).filter(keep).map((result) => ({ outcome, result })));
}

export function flakyResults(outcomes: readonly JobOutcome[]): { outcome: JobOutcome; result: JobResult }[] {
  return resultsWith(outcomes, (result) => result.firstAttempt !== undefined && result.status === "passed");
}

export interface MatrixRun {
  tier: MatrixTier;
  capacity: Capacity;
  outcomes: readonly JobOutcome[];
  notStarted: readonly MatrixJob[];
  seconds: number;
  plannedSeconds: number;
}

export function markdown(run: MatrixRun): string {
  const { outcomes, notStarted } = run;
  const rows = outcomes.map((outcome) => {
    const summary = outcome.summary;
    const stopped = stopReason(outcome);
    const note = stopped === null ? "" : `, ${stopped}`;
    const counts = summary
      ? `${String(summary.passed)} | ${String(summary.failed)}${note} | ${String(summary.flaky)} | ${String(summary.knownBroken)} | ${String(summary.skipped)}`
      : `- | ${stopped ?? `crashed (exit ${String(outcome.exitCode)})`} | - | - | -`;
    return `| ${outcome.job.id} | ${String(outcome.lane)} | ${counts} | ${String(outcome.seconds)} s |`;
  });
  const notStartedRows = notStarted.map((job) => `| ${job.id} | - | - | not started | - | - | - | - |`);
  const stoppedJobs = outcomes.flatMap((outcome) => {
    const stopped = stopReason(outcome);
    if (outcome.summary === null || stopped === null) return [];
    const detail = outcome.summary.interrupted === null ? "" : `: ${outcome.summary.interrupted}`;
    return [`- **${outcome.job.id}** ${stopped}${detail}${logLink(outcome)}`];
  });
  const failures = resultsWith(outcomes, (result) => result.status === "failed").map(({ outcome, result }) => {
    const first = result.firstAttempt ? `; first attempt: ${result.firstAttempt.reason ?? "failed"}${link(result.firstAttempt.report)}` : "";
    return `- **${outcome.job.id} / ${result.scenario}**: ${result.reason ?? "no reason"}${link(result.report)}${first}`;
  });
  const crashed = outcomes.filter((outcome) => outcome.summary === null).map((outcome) => {
    const stopped = stopReason(outcome);
    return `- **${outcome.job.id}** did not report a summary${stopped === null ? "" : ` (${stopped})`}${logLink(outcome)}`;
  });
  const knownBroken = resultsWith(outcomes, (result) => result.status === "known-broken").map(({ outcome, result }) => {
    const breakage = result.knownBreakage === undefined ? "" : `${result.knownBreakage.id}: ${result.knownBreakage.upstream}; `;
    return `- ${outcome.job.id} / ${result.scenario}: ${breakage}${result.reason ?? "no reason"}${link(result.report)}`;
  });
  const flaky = flakyResults(outcomes).map(({ outcome, result }) => `- ${outcome.job.id} / ${result.scenario}: first attempt ${result.firstAttempt?.reason ?? "failed"}${link(result.firstAttempt?.report)}`);
  return [
    `# Scenario matrix (${run.tier})`,
    "",
    `${String(outcomes.length)} jobs in ${minutes(run.seconds)} min on ${String(run.capacity.lanes)} lanes with ${String(run.capacity.memoryBudgetMb)} MB for containers (planned ${minutes(run.plannedSeconds)} min).`,
    ...(notStarted.length > 0 ? ["", `Interrupted: ${String(notStarted.length)} queued jobs were not started.`] : []),
    "",
    "| Job | Lane | Passed | Failed | Flaky | Known broken | Skipped | Time |",
    "|---|---|---|---|---|---|---|---|",
    ...rows,
    ...notStartedRows,
    "",
    ...(failures.length + crashed.length + stoppedJobs.length > 0 ? ["## Failures", "", ...crashed, ...stoppedJobs, ...failures, ""] : []),
    ...(knownBroken.length > 0 ? ["## Known breakages", "", ...knownBroken, ""] : []),
    ...(flaky.length > 0 ? ["## Flaky (passed on the second attempt)", "", ...flaky, ""] : []),
  ].join("\n");
}
