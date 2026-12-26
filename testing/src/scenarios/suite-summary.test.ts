import assert from "node:assert/strict";
import test from "node:test";
import { SUITE_SUMMARY, suiteVerdict } from "./suite-summary";

const EARLIER_SUMMARY = { topology: "standalone", line: "latest", ...suiteVerdict([{ scenario: "smoke", status: "passed" }], null, { clean: true }) };

await test("a summary written before boot problems, unclean stops, and memory were recorded still parses", () => {
  const parsed = SUITE_SUMMARY.parse(EARLIER_SUMMARY);
  assert.deepEqual([parsed.bootProblems, parsed.uncleanStops, parsed.memory], [[], [], []]);
});

await test("boot problems, unclean stops, and memory survive the printed summary", () => {
  const observed = {
    bootProblems: [{ server: "paper", message: "ERROR" }],
    uncleanStops: [{ server: "proxy", exitCode: null }],
    memory: [{ server: "paper", usedMb: 2300 }],
  };
  const printed: unknown = JSON.parse(JSON.stringify({ ...EARLIER_SUMMARY, ...observed }));
  const { bootProblems, uncleanStops, memory, ok } = SUITE_SUMMARY.parse(printed);
  assert.deepEqual({ bootProblems, uncleanStops, memory }, observed);
  assert.equal(ok, true);
});
