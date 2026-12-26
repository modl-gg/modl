import { relative } from "node:path";
import { REPORTS_DIR } from "../lib/paths";
import { isFlaky, SUITE_SUMMARY, type SuiteResult, type SuiteSummary } from "../scenarios/suite-summary";
import { LOAD_TIER, type MatrixJob, type MatrixTier } from "./plan";
import type { Capacity } from "./schedule";

export const JOB_TIMEOUT_MS = 60 * 60_000;

export interface JobOutcome {
  job: MatrixJob;
  lane: number;
  seconds: number;
  exitCode: number;
  timedOut: boolean;
  summary: SuiteSummary | null;
  log: string | null;
  crash: string | null;
}

export function parseSummary(stdout: string): SuiteSummary | null {
  const start = stdout.startsWith("{") ? 0 : stdout.lastIndexOf("\n{") + 1;
  if (stdout.charAt(start) !== "{") return null;
  try {
    const raw: unknown = JSON.parse(stdout.slice(start));
    const parsed = SUITE_SUMMARY.safeParse(raw);
    return parsed.success ? parsed.data : null;
  } catch {
    return null;
  }
}

export function jobFailed(outcome: JobOutcome): boolean {
  return outcome.exitCode !== 0 || outcome.timedOut || outcome.summary?.ok !== true || outcome.summary.skipped > 0;
}

export function stopReason(outcome: JobOutcome): string | null {
  if (outcome.crash !== null) return `the matrix could not run it: ${outcome.crash}`;
  if (outcome.timedOut) return `timed out after ${String(JOB_TIMEOUT_MS / 60_000)} min`;
  if (typeof outcome.summary?.interrupted === "string") return `interrupted (exit ${String(outcome.exitCode)})`;
  const teardown = outcome.summary?.teardown;
  if (teardown?.clean === false) return `teardown left ${teardown.leftovers ?? "containers behind"}`;
  if (outcome.exitCode !== 0 && outcome.summary?.ok === true) return `exited ${String(outcome.exitCode)}`;
  return null;
}

export function outcomeCounts(summary: SuiteSummary): string {
  return `${String(summary.passed)} passed, ${String(summary.failed)} failed, ${String(summary.flaky)} flaky, ${String(summary.inconclusive)} inconclusive, ${String(summary.knownBroken)} known broken, ${String(summary.skipped)} skipped`;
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

function resultsWith(outcomes: readonly JobOutcome[], keep: (result: SuiteResult) => boolean): { outcome: JobOutcome; result: SuiteResult }[] {
  return outcomes.flatMap((outcome) => (outcome.summary?.results ?? []).filter(keep).map((result) => ({ outcome, result })));
}

export function flakyResults(outcomes: readonly JobOutcome[]): { outcome: JobOutcome; result: SuiteResult }[] {
  return resultsWith(outcomes, isFlaky);
}

export function inconclusiveResults(outcomes: readonly JobOutcome[]): { outcome: JobOutcome; result: SuiteResult }[] {
  return resultsWith(outcomes, (result) => result.status === "inconclusive");
}

export function skippedResults(outcomes: readonly JobOutcome[]): { outcome: JobOutcome; result: SuiteResult }[] {
  return resultsWith(outcomes, (result) => result.status === "skipped");
}

export function notProvenResults(tier: MatrixTier, outcomes: readonly JobOutcome[]): { outcome: JobOutcome; result: SuiteResult }[] {
  return tier === LOAD_TIER ? inconclusiveResults(outcomes) : [];
}

export function notCoveredNotice(leftOut: readonly string[]): string | null {
  if (leftOut.length === 0) return null;
  return `Not covered here: ${new Intl.ListFormat("en").format(leftOut)}. Run \`matrix --tier ${LOAD_TIER}\` for them.`;
}

export interface MatrixRun {
  tier: MatrixTier;
  notCovered: string | null;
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
      ? `${String(summary.passed)} | ${String(summary.failed)}${note} | ${String(summary.flaky)} | ${String(summary.inconclusive)} | ${String(summary.knownBroken)} | ${String(summary.skipped)}`
      : `- | ${stopped ?? `crashed (exit ${String(outcome.exitCode)})`} | - | - | - | -`;
    return `| ${outcome.job.id} | ${String(outcome.lane)} | ${counts} | ${String(outcome.seconds)} s |`;
  });
  const notStartedRows = notStarted.map((job) => `| ${job.id} | - | - | not started | - | - | - | - | - |`);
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
  const skipped = skippedResults(outcomes).map(({ outcome, result }) => `- **${outcome.job.id} / ${result.scenario}** was skipped although the plan placed it here: ${result.reason ?? "no reason"}`);
  const crashed = outcomes.filter((outcome) => outcome.summary === null).map((outcome) => {
    const stopped = stopReason(outcome);
    return `- **${outcome.job.id}** did not report a summary${stopped === null ? "" : ` (${stopped})`}${logLink(outcome)}`;
  });
  const knownBroken = resultsWith(outcomes, (result) => result.status === "known-broken").map(({ outcome, result }) => {
    const breakage = result.knownBreakage === undefined ? "" : `${result.knownBreakage.id}: ${result.knownBreakage.upstream}; `;
    return `- ${outcome.job.id} / ${result.scenario}: ${breakage}${result.reason ?? "no reason"}${link(result.report)}`;
  });
  const inconclusive = inconclusiveResults(outcomes).map(({ outcome, result }) => {
    const first = result.firstAttempt ? `; first attempt: ${result.firstAttempt.reason ?? "inconclusive"}${link(result.firstAttempt.report)}` : "";
    return `- ${outcome.job.id} / ${result.scenario}: ${result.reason ?? "no reason"}${link(result.report)}${first}`;
  });
  const inconclusiveHeading = notProvenResults(run.tier, outcomes).length > 0
    ? "## Not proven (measured on a contended host, also on the retry, so this tier fails)"
    : "## Inconclusive (measured on a contended host, also on the retry)";
  const flaky = flakyResults(outcomes).map(({ outcome, result }) => {
    const notes = [
      ...(result.firstAttempt === undefined ? [] : [`first attempt ${result.firstAttempt.reason ?? "failed"}${link(result.firstAttempt.report)}`]),
      ...(result.knownOccurrenceCount === undefined ? [] : [`${result.reason ?? "a known breakage occurred"}${link(result.report)}`]),
    ];
    return `- ${outcome.job.id} / ${result.scenario}: ${notes.join("; ")}`;
  });
  return [
    `# Scenario matrix (${run.tier})`,
    "",
    `${String(outcomes.length)} jobs in ${minutes(run.seconds)} min on ${String(run.capacity.lanes)} lanes with ${String(run.capacity.memoryBudgetMb)} MB for containers (planned ${minutes(run.plannedSeconds)} min).`,
    ...(run.notCovered === null ? [] : ["", run.notCovered]),
    ...(notStarted.length > 0 ? ["", `Interrupted: ${String(notStarted.length)} queued jobs were not started.`] : []),
    "",
    "| Job | Lane | Passed | Failed | Flaky | Inconclusive | Known broken | Skipped | Time |",
    "|---|---|---|---|---|---|---|---|---|",
    ...rows,
    ...notStartedRows,
    "",
    ...(failures.length + skipped.length + crashed.length + stoppedJobs.length > 0 ? ["## Failures", "", ...crashed, ...stoppedJobs, ...failures, ...skipped, ""] : []),
    ...(inconclusive.length > 0 ? [inconclusiveHeading, "", ...inconclusive, ""] : []),
    ...(knownBroken.length > 0 ? ["## Known breakages", "", ...knownBroken, ""] : []),
    ...(flaky.length > 0 ? ["## Flaky (passed on the second attempt, or while a known breakage occurred)", "", ...flaky, ""] : []),
  ].join("\n");
}
