import { z } from "zod";
import { LINE_NAMES, TOPOLOGY_NAMES } from "../lib/state";

const KNOWN_BREAKAGE_NOTE = z.object({ id: z.string(), upstream: z.string() });

const ATTEMPT = z.object({ seconds: z.number().optional(), reason: z.string().optional(), report: z.string().optional() });

const SUITE_RESULT = z.object({
  scenario: z.string(),
  status: z.enum(["passed", "failed", "skipped", "known-broken"]),
  seconds: z.number().optional(),
  reason: z.string().optional(),
  report: z.string().optional(),
  knownBreakage: KNOWN_BREAKAGE_NOTE.optional(),
  firstAttempt: ATTEMPT.optional(),
  knownOccurrences: z.number().optional(),
});

const KNOWN_BREAKAGE_RESULT = KNOWN_BREAKAGE_NOTE.extend({ scenario: z.string(), reason: z.string().optional(), report: z.string().optional() });

const TEARDOWN = z.object({ clean: z.boolean(), leftovers: z.string().optional() });

export const SUITE_SUMMARY = z.object({
  topology: z.enum(TOPOLOGY_NAMES).nullable(),
  line: z.enum(LINE_NAMES).nullable(),
  interrupted: z.string().nullable(),
  passed: z.number(),
  failed: z.number(),
  skipped: z.number(),
  knownBroken: z.number(),
  flaky: z.number(),
  ok: z.boolean(),
  teardown: TEARDOWN.nullable(),
  results: z.array(SUITE_RESULT),
  knownBreakages: z.array(KNOWN_BREAKAGE_RESULT),
});

export type SuiteSummary = z.infer<typeof SUITE_SUMMARY>;
export type SuiteResult = z.infer<typeof SUITE_RESULT>;
export type SuiteStatus = SuiteResult["status"];
export type KnownBreakageNote = z.infer<typeof KNOWN_BREAKAGE_NOTE>;
export type KnownBreakageResult = z.infer<typeof KNOWN_BREAKAGE_RESULT>;
export type Teardown = z.infer<typeof TEARDOWN>;
