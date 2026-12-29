import assert from "node:assert/strict";
import test from "node:test";
import { untilQuiet } from "./console";

const ANSWER = /was banned/;

function printing(...reads: readonly (readonly string[])[]): { printed: () => Promise<readonly string[]>; reads: () => number } {
  let count = 0;
  return {
    printed: async () => {
      const read = reads[Math.min(count, reads.length - 1)] ?? [];
      count += 1;
      return Promise.resolve(read);
    },
    reads: () => count,
  };
}

await test("the wait ends at the answer, without the quiet time", async () => {
  const log = printing([], ["Steve was banned"]);
  assert.equal(await untilQuiet(log.printed, { until: ANSWER, settleMs: 60_000, timeoutMs: 60_000 }), "Steve was banned");
  assert.equal(log.reads(), 2);
});

await test("the answer counts even when it is not about the players asked for", async () => {
  const log = printing(["198.51.100.9 was banned"]);
  assert.equal(await untilQuiet(log.printed, { until: ANSWER, about: /Steve/, settleMs: 60_000, timeoutMs: 60_000 }), "198.51.100.9 was banned");
});

await test("an answer that never comes ends with the quiet rule and does not fail", async () => {
  assert.equal(await untilQuiet(printing(["something else"]).printed, { until: ANSWER, settleMs: 50, timeoutMs: 60_000 }), null);
});

await test("a silent command ends at the limit", async () => {
  assert.equal(await untilQuiet(printing([]).printed, { until: ANSWER, settleMs: 50, timeoutMs: 250 }), null);
  assert.equal(await untilQuiet(printing(["unrelated"]).printed, { about: /Steve/, settleMs: 50, timeoutMs: 250 }), null);
});
