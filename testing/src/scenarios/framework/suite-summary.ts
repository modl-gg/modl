import { z } from "zod";
import { LINE_NAMES, TOPOLOGY_NAMES } from "../../lib/environment/state";

const KNOWN_BREAKAGE_NOTE = z.object({ id: z.string(), upstream: z.string() });

const ATTEMPT = z.object({ seconds: z.number().optional(), reason: z.string().optional(), report: z.string().optional() });

const SUITE_RESULT = z.object({
  scenario: z.string(),
  status: z.enum(["passed", "failed", "skipped", "known-broken", "inconclusive"]),
  seconds: z.number().optional(),
  reason: z.string().optional(),
  report: z.string().optional(),
  knownBreakage: KNOWN_BREAKAGE_NOTE.optional(),
  firstAttempt: ATTEMPT.optional(),
  knownOccurrenceCount: z.number().optional(),
});

const KNOWN_BREAKAGE_RESULT = KNOWN_BREAKAGE_NOTE.extend({ scenario: z.string(), reason: z.string().optional(), report: z.string().optional() });

const TEARDOWN = z.object({ clean: z.boolean(), leftovers: z.string().optional() });

const BOOT_PROBLEM = z.object({ server: z.string(), message: z.string() });

const UNCLEAN_STOP = z.object({ server: z.string(), exitCode: z.number().nullable() });

const USED_MEMORY = z.object({ server: z.string(), usedMb: z.number() });

export const SUITE_SUMMARY = z.object({
  topology: z.enum(TOPOLOGY_NAMES).nullable(),
  line: z.enum(LINE_NAMES).nullable(),
  interrupted: z.string().nullable(),
  passed: z.number(),
  failed: z.number(),
  skipped: z.number(),
  knownBroken: z.number(),
  flaky: z.number(),
  inconclusive: z.number(),
  ok: z.boolean(),
  teardown: TEARDOWN.nullable(),
  results: z.array(SUITE_RESULT),
  knownBreakages: z.array(KNOWN_BREAKAGE_RESULT),
  bootProblems: z.array(BOOT_PROBLEM).default([]),
  uncleanStops: z.array(UNCLEAN_STOP).default([]),
  memory: z.array(USED_MEMORY).default([]),
});

export type SuiteSummary = z.infer<typeof SUITE_SUMMARY>;
export type SuiteResult = z.infer<typeof SUITE_RESULT>;
export type SuiteStatus = SuiteResult["status"];
export type KnownBreakageNote = z.infer<typeof KNOWN_BREAKAGE_NOTE>;
export type KnownBreakageResult = z.infer<typeof KNOWN_BREAKAGE_RESULT>;
export type Teardown = z.infer<typeof TEARDOWN>;

export type SuiteObservations = Pick<SuiteSummary, "bootProblems" | "uncleanStops" | "memory">;

export type SuiteCounts = Pick<SuiteSummary, "passed" | "failed" | "skipped" | "knownBroken" | "flaky" | "inconclusive">;

export function isFlaky(result: SuiteResult): boolean {
  return result.status === "passed" && (result.firstAttempt !== undefined || result.knownOccurrenceCount !== undefined);
}

export function worthRetrying(result: SuiteResult): boolean {
  return result.knownBreakage === undefined && (result.status === "failed" || result.status === "inconclusive");
}

export function settleRetry(first: SuiteResult, retry: SuiteResult): SuiteResult {
  const firstAttempt = { seconds: first.seconds, reason: first.reason, report: first.report };
  switch (retry.status) {
    case "passed":
    case "failed":
      return { ...retry, firstAttempt };
    case "skipped":
      return { ...first, firstAttempt };
    case "inconclusive":
      return first.status === "failed" ? { ...first, firstAttempt } : { ...retry, firstAttempt };
    case "known-broken": {
      if (first.status === "inconclusive") return { ...first, firstAttempt };
      const reason = `${first.reason ?? "the first attempt failed"}; the retry then failed with known breakage ${retry.knownBreakage?.id ?? "without an id"}`;
      return { ...first, status: "failed", reason, firstAttempt };
    }
  }
}

export function suiteCounts(results: readonly SuiteResult[]): SuiteCounts {
  const count = (status: SuiteStatus) => results.filter((result) => result.status === status).length;
  return {
    passed: count("passed"),
    failed: count("failed"),
    skipped: count("skipped"),
    knownBroken: count("known-broken"),
    flaky: results.filter(isFlaky).length,
    inconclusive: count("inconclusive"),
  };
}

function knownBreakageResults(results: readonly SuiteResult[]): KnownBreakageResult[] {
  return results.flatMap((result) =>
    result.status === "known-broken" && result.knownBreakage !== undefined ? [{ scenario: result.scenario, ...result.knownBreakage, reason: result.reason, report: result.report }] : [],
  );
}

export type SuiteVerdict = SuiteCounts & Pick<SuiteSummary, "interrupted" | "ok" | "teardown" | "results" | "knownBreakages">;

export function suiteVerdict(results: SuiteResult[], interrupted: string | null, teardown: Teardown | null): SuiteVerdict {
  const counts = suiteCounts(results);
  return {
    interrupted,
    ...counts,
    ok: interrupted === null && counts.failed === 0 && teardown?.clean !== false,
    teardown,
    results,
    knownBreakages: knownBreakageResults(results),
  };
}
