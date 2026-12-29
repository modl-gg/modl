import { relative } from "node:path";
import { isFlaky, SUITE_SUMMARY, type SuiteResult, type SuiteSummary } from "../scenarios/framework/suite-summary";
import { LOAD_TIER, type MatrixJob, type MatrixTier } from "./plan";
import type { CarriedPass } from "./saved-runs";
import type { Capacity } from "./schedule";

const SHORTEST_TIMEOUT_MS = 60 * 60_000;
const TIMEOUT_SHARE_OF_ESTIMATE = 4;
const LIST = new Intl.ListFormat("en");

export function jobTimeoutMs(job: Pick<MatrixJob, "estimateSeconds">): number {
  return Math.max(SHORTEST_TIMEOUT_MS, TIMEOUT_SHARE_OF_ESTIMATE * job.estimateSeconds * 1000);
}

export interface JobOutcome {
  job: MatrixJob;
  lane: number;
  seconds: number;
  exitCode: number;
  timedOut: boolean;
  summary: SuiteSummary | null;
  log: string | null;
  crash: string | null;
  inputsUnchanged: boolean;
}

export type JobRun = Omit<JobOutcome, "inputsUnchanged">;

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

export function stopReason(outcome: JobRun): string | null {
  if (outcome.crash !== null) return `the matrix could not run it: ${outcome.crash}`;
  if (outcome.timedOut) return `timed out after ${minutes(jobTimeoutMs(outcome.job) / 1000)} min`;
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

function link(directory: string, path: string | undefined): string {
  return path === undefined ? "" : ` ([report](${relative(directory, path)}))`;
}

function logLink(directory: string, outcome: JobOutcome): string {
  return outcome.log === null ? "" : `; see [its log](${relative(directory, outcome.log)})`;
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

export function notProvenResults(tiers: readonly MatrixTier[], outcomes: readonly JobOutcome[]): { outcome: JobOutcome; result: SuiteResult }[] {
  return tiers.includes(LOAD_TIER) ? inconclusiveResults(outcomes) : [];
}

export function notCoveredNotice(leftOut: readonly string[]): string | null {
  if (leftOut.length === 0) return null;
  return `Not covered here: ${LIST.format(leftOut)}. Run \`matrix --tier ${LOAD_TIER}\` for them.`;
}

export interface MatrixRun {
  tiers: readonly MatrixTier[];
  startedAt: Date;
  finished: boolean;
  partial: boolean;
  notCovered: string | null;
  capacity: Capacity;
  jobs: readonly MatrixJob[];
  outcomes: readonly JobOutcome[];
  carried: readonly CarriedPass[];
  seconds: number;
  plannedSeconds: number;
}

export function jobsWithoutOutcome(run: Pick<MatrixRun, "jobs" | "outcomes">): MatrixJob[] {
  const settled = new Set(run.outcomes.map((outcome) => outcome.job.id));
  return run.jobs.filter((job) => !settled.has(job.id));
}

function flakyNotes(directory: string, result: SuiteResult): string {
  return [
    ...(result.firstAttempt === undefined ? [] : [`first attempt ${result.firstAttempt.reason ?? "failed"}${link(directory, result.firstAttempt.report)}`]),
    ...(result.knownOccurrenceCount === undefined ? [] : [`${result.reason ?? "a known breakage occurred"}${link(directory, result.report)}`]),
  ].join("; ");
}

function carriedLines(carried: readonly CarriedPass[]): string[] {
  const places = new Map<string, string[]>();
  for (const { run, place, result } of carried) {
    const source = `${place} in ${run}`;
    const seconds = result.seconds === undefined ? "" : ` (${String(Math.round(result.seconds))} s)`;
    places.set(source, [...(places.get(source) ?? []), `${result.scenario}${seconds}`]);
  }
  return [...places.entries()].map(([source, scenarios]) => `- ${source}: ${scenarios.join(", ")}`);
}

function serverNotes(outcomes: readonly JobOutcome[], notes: (summary: SuiteSummary) => string[]): string[] {
  return outcomes.flatMap((outcome) => (outcome.summary === null ? [] : notes(outcome.summary).map((note) => `- ${outcome.job.id} / ${note}`)));
}

function memoryRows(outcomes: readonly JobOutcome[]): string[] {
  const highest = new Map<string, { usedMb: number; job: string }>();
  for (const { job, summary } of outcomes) for (const { server, usedMb } of summary?.memory ?? []) {
    const key = `${job.topology} | ${server}`;
    if (usedMb > (highest.get(key)?.usedMb ?? -1)) highest.set(key, { usedMb, job: job.id });
  }
  return [...highest.entries()].sort(([left], [right]) => left.localeCompare(right)).map(([server, { usedMb, job }]) => `| ${server} | ${String(Math.round(usedMb))} MB | ${job} |`);
}

function section(heading: string, lines: readonly string[]): string[] {
  return lines.length === 0 ? [] : [heading, "", ...lines, ""];
}

function unfinishedNotice(run: MatrixRun, open: readonly MatrixJob[]): string[] {
  if (!run.finished) return ["", `Not finished: ${String(open.length)} of ${String(run.jobs.length)} jobs have no result yet.`];
  return open.length === 0 ? [] : ["", `Interrupted: ${String(open.length)} queued jobs were not started.`];
}

export function markdown(run: MatrixRun, directory: string): string {
  const { outcomes } = run;
  const open = jobsWithoutOutcome(run);
  const rows = outcomes.map((outcome) => {
    const summary = outcome.summary;
    const stopped = stopReason(outcome);
    const note = stopped === null ? "" : `, ${stopped}`;
    const counts = summary
      ? `${String(summary.passed)} | ${String(summary.failed)}${note} | ${String(summary.flaky)} | ${String(summary.inconclusive)} | ${String(summary.knownBroken)} | ${String(summary.skipped)}`
      : `- | ${stopped ?? `crashed (exit ${String(outcome.exitCode)})`} | - | - | - | -`;
    return `| ${outcome.job.id} | ${String(outcome.lane)} | ${counts} | ${String(outcome.seconds)} s |`;
  });
  const openRows = open.map((job) => `| ${job.id} | - | - | ${run.finished ? "not started" : "no result yet"} | - | - | - | - | - |`);
  const stoppedJobs = outcomes.flatMap((outcome) => {
    const stopped = stopReason(outcome);
    if (outcome.summary === null || stopped === null) return [];
    const detail = outcome.summary.interrupted === null ? "" : `: ${outcome.summary.interrupted}`;
    return [`- **${outcome.job.id}** ${stopped}${detail}${logLink(directory, outcome)}`];
  });
  const failures = resultsWith(outcomes, (result) => result.status === "failed").map(({ outcome, result }) => {
    const first = result.firstAttempt ? `; first attempt: ${result.firstAttempt.reason ?? "failed"}${link(directory, result.firstAttempt.report)}` : "";
    return `- **${outcome.job.id} / ${result.scenario}**: ${result.reason ?? "no reason"}${link(directory, result.report)}${first}`;
  });
  const skipped = skippedResults(outcomes).map(({ outcome, result }) => `- **${outcome.job.id} / ${result.scenario}** was skipped although the plan placed it here: ${result.reason ?? "no reason"}`);
  const crashed = outcomes.filter((outcome) => outcome.summary === null).map((outcome) => {
    const stopped = stopReason(outcome);
    return `- **${outcome.job.id}** did not report a summary${stopped === null ? "" : ` (${stopped})`}${logLink(directory, outcome)}`;
  });
  const knownBroken = resultsWith(outcomes, (result) => result.status === "known-broken").map(({ outcome, result }) => {
    const breakage = result.knownBreakage === undefined ? "" : `${result.knownBreakage.id}: ${result.knownBreakage.upstream}; `;
    return `- ${outcome.job.id} / ${result.scenario}: ${breakage}${result.reason ?? "no reason"}${link(directory, result.report)}`;
  });
  const inconclusive = inconclusiveResults(outcomes).map(({ outcome, result }) => {
    const first = result.firstAttempt ? `; first attempt: ${result.firstAttempt.reason ?? "inconclusive"}${link(directory, result.firstAttempt.report)}` : "";
    return `- ${outcome.job.id} / ${result.scenario}: ${result.reason ?? "no reason"}${link(directory, result.report)}${first}`;
  });
  const inconclusiveHeading = notProvenResults(run.tiers, outcomes).length > 0
    ? "## Not proven (measured on a contended host, also on the retry, so this tier fails)"
    : "## Inconclusive (measured on a contended host, also on the retry)";
  const flaky = [
    ...flakyResults(outcomes).map(({ outcome, result }) => `- ${outcome.job.id} / ${result.scenario}: ${flakyNotes(directory, result)}`),
    ...run.carried.filter(({ result }) => isFlaky(result)).map(({ run: source, place, result }) => `- ${place} / ${result.scenario} (carried over from ${source}): ${flakyNotes(directory, result)}`),
  ];
  const bootProblems = serverNotes(outcomes, ({ bootProblems: problems }) => problems.map(({ server, message }) => `${server}: ${message.replace(/\s*\n\s*/g, " ")}`));
  const uncleanStops = serverNotes(outcomes, ({ uncleanStops: stops }) => stops.map(({ server, exitCode }) => `${server}: ${exitCode === null ? "no exit code" : `exit code ${String(exitCode)}`}`));
  const memory = memoryRows(outcomes);
  return [
    `# Scenario matrix (${[...run.tiers, ...(run.partial ? ["partial"] : [])].join(", ")})`,
    "",
    `${String(outcomes.length)} jobs in ${minutes(run.seconds)} min on ${String(run.capacity.lanes)} lanes with ${String(run.capacity.memoryBudgetMb)} MB for containers (planned ${minutes(run.plannedSeconds)} min).`,
    ...(run.notCovered === null ? [] : ["", run.notCovered]),
    ...(run.carried.length === 0 ? [] : ["", `${String(run.carried.length)} passes were carried over from earlier runs on the same inputs.`]),
    ...unfinishedNotice(run, open),
    "",
    "| Job | Lane | Passed | Failed | Flaky | Inconclusive | Known broken | Skipped | Time |",
    "|---|---|---|---|---|---|---|---|---|",
    ...rows,
    ...openRows,
    "",
    ...section("## Failures", [...crashed, ...stoppedJobs, ...failures, ...skipped]),
    ...section(inconclusiveHeading, inconclusive),
    ...section("## Known breakages", knownBroken),
    ...section("## Flaky (passed on the second attempt, or while a known breakage occurred)", flaky),
    ...section("## Carried over", carriedLines(run.carried)),
    ...section("## Console problems during the boot (information, not a failure)", bootProblems),
    ...section("## Servers that did not stop cleanly at the teardown (information, not a failure)", uncleanStops),
    ...section("## Highest memory use before the teardown (information)", memory.length === 0 ? [] : ["| Topology | Server | Memory | Job |", "|---|---|---|---|", ...memory]),
  ].join("\n");
}
