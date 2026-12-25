import assert from "node:assert/strict";
import test from "node:test";
import { QuietPolls, type PageState } from "./ready";

function pollsUntilReady(states: readonly PageState[]): number {
  const polls = new QuietPolls();
  return states.findIndex((state) => polls.isReady(state)) + 1;
}

function repeated(count: number, changes: number, ...blockers: string[]): PageState[] {
  return Array.from({ length: count }, () => ({ blockers, changes }));
}

await test("a page is ready after five polls in a row without a blocker or a change", () => {
  assert.equal(pollsUntilReady(repeated(5, 7)), 5);
  assert.equal(pollsUntilReady(repeated(4, 7)), 0);
});

await test("a blocker starts the count again", () => {
  assert.equal(pollsUntilReady([...repeated(4, 7), ...repeated(1, 7, "fonts"), ...repeated(5, 7)]), 10);
});

await test("a change starts the count again, and a page that always changes is never ready", () => {
  assert.equal(pollsUntilReady([...repeated(4, 7), ...repeated(6, 8)]), 10);
  assert.equal(pollsUntilReady(Array.from({ length: 50 }, (_, changes) => ({ blockers: [], changes }))), 0);
});
