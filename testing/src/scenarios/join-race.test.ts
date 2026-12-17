import assert from "node:assert/strict";
import test from "node:test";
import type { ConsoleProblem } from "../lib/console-policy";
import { JoinRaceLedger, type KnownJoinRace } from "./join-race";

const SIGNATURE = "\tat net.neoforged.neoforge.network.filters.NetworkFilters.cleanIfNecessary(NetworkFilters.java:63)";

function problem(ts: string, trace: string = SIGNATURE): ConsoleProblem {
  return { server: "neoforge", ts, level: "ERROR", message: "Failed to handle packet", trace: [trace] };
}

function ledger(recorded: string[]): JoinRaceLedger {
  const race: KnownJoinRace = {
    id: "loader-join-race",
    symptom: /Network Protocol Error$/,
    console: /NetworkFilters\.cleanIfNecessary/,
    upstream: "upstream",
    retries: 2,
    occurred: (detail) => recorded.push(detail),
  };
  return new JoinRaceLedger(race);
}

await test("a refusal pairs with the first unpaired signature since its join and records it once", () => {
  const recorded: string[] = [];
  const races = ledger(recorded);
  const first = problem("10:00:01");

  assert.deepEqual(races.refusal("Bot0", "Network Protocol Error", [first]), first);
  assert.equal(races.refusal("Bot1", "Network Protocol Error", [first]), undefined);
  assert.equal(recorded.length, 1);
  assert.match(recorded[0] ?? "", /^Bot0 refused with Network Protocol Error; neoforge: Failed to handle packet$/);
});

await test("a refusal without the symptom or the server's signature pairs nothing", () => {
  const recorded: string[] = [];
  const races = ledger(recorded);

  assert.equal(races.refusal("Bot0", "You are banned", [problem("10:00:01")]), undefined);
  assert.equal(races.refusal("Bot0", "Network Protocol Error", [problem("10:00:01", "\tat some.other.Frame")]), undefined);
  assert.deepEqual(recorded, []);
});

await test("only problems paired with a refusal or a join are tolerated, and each is still reported", () => {
  const recorded: string[] = [];
  const races = ledger(recorded);
  const refusedJoin = problem("10:00:01");
  const successfulJoin = problem("10:00:02");
  const unpaired = problem("10:00:03");
  races.refusal("Bot0", "Network Protocol Error", [refusedJoin]);
  races.joined("Bot1", [refusedJoin, successfulJoin]);

  assert.deepEqual(races.tolerated([refusedJoin, successfulJoin, unpaired]), [refusedJoin, successfulJoin]);
  assert.equal(recorded.length, 2);
  assert.match(recorded[1] ?? "", /^Bot1 joined; neoforge: Failed to handle packet$/);
});
