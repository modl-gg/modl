import assert from "node:assert/strict";
import test from "node:test";
import { OwedRestarts } from "./owed-restarts";

const FIRST = new Date("2026-12-26T10:00:00.000Z");
const LATER = new Date("2026-12-26T10:05:00.000Z");

interface Ledger {
  owed: OwedRestarts;
  saved: Record<string, string>[];
}

function ledger(times: Readonly<Record<string, string>> = {}): Ledger {
  const saved: Record<string, string>[] = [];
  return { owed: new OwedRestarts(times, (written) => saved.push(written)), saved };
}

await test("a restart owed twice keeps its first time and is saved once", () => {
  const { owed, saved } = ledger();
  owed.owe("paper", FIRST);
  owed.owe("paper", LATER);
  assert.equal(owed.since("paper"), FIRST.toISOString());
  assert.deepEqual(saved, [{ paper: FIRST.toISOString() }]);
});

await test("a stopped server owes nothing, and the other servers still do", () => {
  const { owed, saved } = ledger({ paper: FIRST.toISOString(), proxy: FIRST.toISOString() });
  owed.stopped("paper");
  owed.stopped("paper");
  assert.equal(owed.since("paper"), null);
  assert.deepEqual(owed.servers(), ["proxy"]);
  assert.deepEqual(saved, [{ proxy: FIRST.toISOString() }]);
});

await test("a server that stopped and owes again has a new time", () => {
  const { owed } = ledger({ paper: FIRST.toISOString() });
  owed.stopped("paper");
  owed.owe("paper", LATER);
  assert.equal(owed.since("paper"), LATER.toISOString());
});
