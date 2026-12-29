import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import type { ConsoleProblem } from "../../lib/console/console-policy";
import { SCENARIOS } from "../index";
import { JoinRaceLedger, type KnownJoinRace } from "./join-race";
import { KNOWN_BREAKAGES_FILE, KnownBreakages } from "./known-breakages";

const SIGNATURE = "\tat net.neoforged.neoforge.network.filters.NetworkFilters.cleanIfNecessary(NetworkFilters.java:63)";

const VANILLA_FILTER_RACE = "neoforge-26-4-vanilla-filter-race";
const FILTER_FRAME = "\tat TRANSFORMER/neoforge@26.4.0.34-beta/net.neoforged.neoforge.network.filters.NetworkFilters.cleanIfNecessary(NetworkFilters.java:63)";
const INJECT_FRAME = "\tat TRANSFORMER/neoforge@26.4.0.34-beta/net.neoforged.neoforge.network.filters.NetworkFilters.injectIfNecessary(NetworkFilters.java:31)";
const PIPELINE_FRAME = "\tat io.netty.channel.DefaultChannelPipeline.remove(DefaultChannelPipeline.java:366)";

function problem(ts: string, ...trace: string[]): ConsoleProblem {
  return { server: "neoforge", ts, level: "ERROR", message: "Failed to handle packet", trace: trace.length === 0 ? [SIGNATURE] : trace };
}

function vanillaFilterRace(): RegExp {
  const raw: unknown = JSON.parse(readFileSync(KNOWN_BREAKAGES_FILE, "utf8"));
  const entry = KnownBreakages.parse(raw, SCENARIOS.map((scenario) => scenario.name)).all().find((candidate) => candidate.id === VANILLA_FILTER_RACE);
  if (entry?.effect.kind !== "join-race") throw new Error(`${VANILLA_FILTER_RACE} is not a join race in ${KNOWN_BREAKAGES_FILE}`);
  return entry.effect.console;
}

function committedLedger(): JoinRaceLedger {
  return new JoinRaceLedger({ id: VANILLA_FILTER_RACE, symptom: /Network Protocol Error$/, console: vanillaFilterRace(), upstream: "upstream", retries: 5, occurred: () => undefined });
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

const JOIN_MARKS = { neoforge: "2026-12-22T10:00:02Z" };

await test("a step tolerates the problems paired with its refusals, and every signature logged from its first join on", () => {
  const recorded: string[] = [];
  const races = ledger(recorded);
  const refusedJoin = problem("10:00:01");
  const successfulJoin = problem("10:00:02");
  const other = problem("10:00:03", "\tat some.other.Frame");
  races.refusal("Bot0", "Network Protocol Error", [refusedJoin]);

  assert.deepEqual(races.tolerated([refusedJoin, successfulJoin, other], []), [refusedJoin]);
  races.joined("Bot1", JOIN_MARKS);
  assert.deepEqual(races.firstJoinMarks, JOIN_MARKS);
  assert.deepEqual(races.tolerated([refusedJoin, successfulJoin, other], [successfulJoin, other]), [refusedJoin, successfulJoin]);
  assert.equal(recorded.length, 2);
  assert.match(recorded[1] ?? "", /^Bot1 joined; neoforge: Failed to handle packet$/);
});

await test("a signature logged before the first join of a step stays a failure", () => {
  const recorded: string[] = [];
  const races = ledger(recorded);
  const beforeJoin = problem("10:00:01");
  const afterJoin = problem("10:00:03");
  races.joined("Bot1", JOIN_MARKS);

  assert.deepEqual(races.tolerated([beforeJoin, afterJoin], [afterJoin]), [afterJoin]);
  assert.equal(recorded.length, 1);
});

await test("the joins of a step are not carried into the next step", () => {
  const races = ledger([]);
  const later = problem("10:00:04");
  races.joined("Bot1", JOIN_MARKS);
  assert.deepEqual(races.tolerated([], []), []);

  assert.equal(races.firstJoinMarks, null);
  assert.deepEqual(races.tolerated([later], []), []);
});

await test("the vanilla filter race tolerates exactly its two documented forms", () => {
  const duplicate = problem("10:00:01", "java.lang.IllegalArgumentException: Duplicate handler name: neoforge:vanilla_filter", INJECT_FRAME);
  const missing = problem("10:00:02", "java.util.NoSuchElementException: net.neoforged.neoforge.network.filters.VanillaConnectionNetworkFilter", PIPELINE_FRAME, FILTER_FRAME, INJECT_FRAME);
  const races = committedLedger();

  assert.deepEqual(races.refusal("Bot0", "Network Protocol Error", [duplicate]), duplicate);
  assert.deepEqual(races.refusal("Bot1", "Network Protocol Error", [missing]), missing);
});

await test("the vanilla filter race does not tolerate any other failure through the network filters", () => {
  const races = committedLedger();
  const otherFailures = [
    problem("10:00:01", "java.lang.NullPointerException: Cannot invoke \"Object.getClass()\"", FILTER_FRAME, INJECT_FRAME),
    problem("10:00:02", "java.lang.IllegalStateException: unexpected pipeline", INJECT_FRAME),
    problem("10:00:03", "java.lang.IllegalArgumentException: Duplicate handler name: other:filter", INJECT_FRAME),
    problem("10:00:04", "java.util.NoSuchElementException: some.other.Handler", PIPELINE_FRAME, "\tat some.other.Frame"),
  ];

  for (const failure of otherFailures) assert.equal(races.refusal("Bot0", "Network Protocol Error", [failure]), undefined, failure.trace.join("\n"));
  races.joined("Bot1", JOIN_MARKS);
  assert.deepEqual(races.tolerated(otherFailures, otherFailures), []);
});
