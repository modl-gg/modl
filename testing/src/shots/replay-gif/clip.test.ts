import assert from "node:assert/strict";
import test from "node:test";
import { isCloseDuel, lastDuel } from "./clip";
import type { FighterTrack } from "./track";

function fighter(name: string, hurts: readonly number[], diedAt: number | null): FighterTrack {
  return { entityId: 1, name, hurts: [...hurts], diedAt, samples: [] };
}

void test("the clip starts before the first blow of the last duel and ends right after the kill", () => {
  const tracks = [fighter("winner", [5000, 41_000, 43_000], null), fighter("loser", [6000, 40_000, 42_000, 45_000], 45_000)];
  const clip = { startMs: 38_300, endMs: 45_200 };
  assert.deepEqual(lastDuel(tracks), clip);
  assert.ok(isCloseDuel(tracks, clip));
});

void test("a duel that nobody lost has no clip, and a one-sided duel is not close", () => {
  assert.equal(lastDuel([fighter("one", [1000], null), fighter("two", [2000], null)]), null);
  assert.ok(!isCloseDuel([fighter("winner", [41_000], null), fighter("loser", [40_000, 42_000, 45_000], 45_000)], { startMs: 38_300, endMs: 45_200 }));
});
