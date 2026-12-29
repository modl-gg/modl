import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { ARTIFACTS } from "../../lib/artifacts";
import { lineNamed, lineTopologies } from "../../lib/server/lines";
import { VOICE_HOSTS, type LineName, type TopologyName, type UpOptions } from "../../lib/environment/state";
import { upOptions } from "../../lib/environment/up-request";
import { voiceHostUnavailable } from "../../lib/voice/hosts";
import { notApplicableReason, type ScenarioReport } from "./framework";
import { resultOf, SCENARIOS, scenarioByName } from "../index";
import { HARNESS_PINS, KNOWN_BREAKAGES_FILE, KnownBreakages, pinName, type PinKey, type PinnedVersion } from "./known-breakages";
import { settleRetry, worthRetrying, type SuiteResult } from "./suite-summary";

const NAMES = SCENARIOS.map((scenario) => scenario.name);
const BRAND_PROBLEM = "java.lang.IllegalStateException: Brand already set to vanilla";

function entry(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id: "proxy-brand",
    scenarios: ["smoke"],
    topologies: ["network-bungee"],
    lines: ["latest"],
    pins: { bungeecord: ARTIFACTS.bungeecord.version },
    symptom: "Brand already set",
    upstream: "the proxy resends the brand",
    since: "2026-12-16",
    ...overrides,
  };
}

function registry(overrides: Record<string, unknown> = {}, pinnedVersion?: PinnedVersion): KnownBreakages {
  return KnownBreakages.parse([entry(overrides)], NAMES, pinnedVersion);
}

function report(status: ScenarioReport["status"], options: { reason?: string; problem?: string; topology?: TopologyName; line?: LineName } = {}): ScenarioReport {
  const problems = options.problem === undefined ? [] : [{ server: "lobby", ts: "", level: "ERROR", message: "Couldn't handle custom payload", trace: [options.problem] }];
  return {
    scenario: "smoke",
    description: "",
    topology: options.topology ?? "network-bungee",
    line: options.line ?? "latest",
    startedAt: "2026-12-16T00:00:00.000Z",
    status,
    ...(options.reason === undefined ? {} : { reason: options.reason }),
    steps: [{ name: "a player switches servers", ok: status !== "failed", ms: 1, checks: [], evidence: [], consoleProblems: problems }],
    notes: [],
  };
}

function judged(breakages: KnownBreakages, run: ScenarioReport): SuiteResult {
  return resultOf(run, breakages.judge(run));
}

function attemptOf(result: SuiteResult): SuiteResult["firstAttempt"] {
  return { seconds: result.seconds, reason: result.reason, report: result.report };
}

function placesOn(line: LineName, topology: TopologyName): UpOptions[] {
  const base = upOptions({ topology, line });
  return VOICE_HOSTS.filter((voice) => voiceHostUnavailable({ ...base, voice }) === null).map((voice) => upOptions({ topology, line, voice }));
}

await test("the committed registry is valid, names real scenarios, and each entry applies where it is bound", () => {
  const raw: unknown = JSON.parse(readFileSync(KNOWN_BREAKAGES_FILE, "utf8"));
  const breakages = KnownBreakages.parse(raw, NAMES);
  for (const breakage of breakages.all()) {
    const places = breakage.lines.flatMap((line) => breakage.topologies.filter((topology) => lineTopologies(lineNamed(line)).includes(topology)).flatMap((topology) => placesOn(line, topology)));
    const scenarios = breakage.scenarios === "all" ? SCENARIOS : breakage.scenarios.map(scenarioByName);
    if (breakage.scenarios !== "all") {
      for (const scenario of scenarios) assert.ok(places.some((options) => notApplicableReason(scenario, options) === null), `${breakage.id} binds ${scenario.name} where it never runs`);
    }
    assert.ok(places.some((options) => scenarios.some((scenario) => notApplicableReason(scenario, options) === null)), `${breakage.id} applies nowhere`);
  }
});

await test("every committed entry is bound to the current pins, so a pin bump needs the entry rebound or removed", () => {
  const raw: unknown = JSON.parse(readFileSync(KNOWN_BREAKAGES_FILE, "utf8"));
  for (const breakage of KnownBreakages.parse(raw, NAMES).all()) {
    for (const pin of breakage.pins) {
      assert.equal(HARNESS_PINS(pin.key), pin.version, `${breakage.id} is bound to ${pinName(pin.key)} ${pin.version}; rerun its scenarios on the new pin, then rebind or remove it`);
    }
  }
});

await test("a failure that shows the symptom is known broken and is not retried", () => {
  const judgement = registry().judge(report("failed", { reason: "the bot was disconnected", problem: BRAND_PROBLEM }));
  assert.equal(judgement.kind, "known-broken");
  assert.equal(judgement.status, "known-broken");
  assert.equal(judgement.reason, "the bot was disconnected");
  assert.ok(!worthRetrying(judged(registry(), report("failed", { reason: "the bot was disconnected", problem: BRAND_PROBLEM }))));
  assert.equal(registry().judge(report("failed", { reason: BRAND_PROBLEM })).kind, "known-broken");
});

await test("a failure without the symptom stays a failure and is retried", () => {
  const failing = report("failed", { reason: "a check failed", problem: "java.lang.NullPointerException" });
  assert.deepEqual(registry().judge(failing), { kind: "as-run", status: "failed", reason: "a check failed" });
  assert.ok(worthRetrying(judged(registry(), failing)));
});

await test("a pass where a breakage is in force fails and names the entry to remove", () => {
  const judgement = registry().judge(report("passed"));
  assert.equal(judgement.kind, "breakage-gone");
  assert.equal(judgement.status, "failed");
  assert.match(judgement.reason, /known breakage proxy-brand no longer happens; remove it/);
  assert.ok(!worthRetrying(judged(registry(), report("passed"))));
});

await test("an entry applies only to its scenarios, topologies, lines, and current pins", () => {
  const otherPin: PinnedVersion = (key: PinKey) => `${HARNESS_PINS(key)}-next`;
  const failing = report("failed", { problem: BRAND_PROBLEM });
  assert.equal(registry({}, otherPin).judge(failing).kind, "as-run");
  assert.equal(registry({}, otherPin).judge(report("passed")).kind, "as-run");
  assert.equal(registry().judge(report("failed", { problem: BRAND_PROBLEM, topology: "network" })).kind, "as-run");
  assert.equal(registry().judge(report("failed", { problem: BRAND_PROBLEM, line: "1.21" })).kind, "as-run");
  assert.equal(registry({ scenarios: ["ban-kick"] }).judge(failing).kind, "as-run");
  assert.equal(registry().judge(report("skipped")).kind, "as-run");
});

await test("an invalid registry is refused", () => {
  assert.throws(() => registry({ symptom: "(" }), /symptom is not a regular expression/);
  assert.throws(() => registry({ pins: { nothing: "1" } }), /neither an artifact/);
  assert.throws(() => registry({ pins: { "server:no-such-line": "1" } }), /neither an artifact/);
  assert.throws(() => registry({ pins: {} }), /at least one artifact/);
  assert.throws(() => registry({ effect: { kind: "join-race", retries: 0, console: "x" } }));
  assert.throws(() => registry({ effect: { kind: "join-race", retries: 1 } }));
  assert.throws(() => registry({ scenarios: "some" }));
  assert.throws(() => registry({ scenarios: ["no-such-scenario"] }), /no-such-scenario/);
  assert.throws(() => registry({ topologies: ["lan"] }));
  assert.throws(() => registry({ since: "yesterday" }));
  assert.throws(() => registry({ symptom: undefined }));
  assert.throws(() => KnownBreakages.parse([entry(), entry()], NAMES), /unique/);
});

await test("only the failing step's console problems count as evidence", () => {
  const failing = report("failed", { reason: "a check failed" });
  const passedWithProblems = { name: "an earlier step allowed console errors", ok: true, ms: 1, checks: [], evidence: [], consoleProblems: [{ server: "lobby", ts: "", level: "ERROR", message: BRAND_PROBLEM, trace: [] }] };
  const judgement = registry().judge({ ...failing, steps: [passedWithProblems, ...failing.steps] });
  assert.equal(judgement.kind, "as-run");
  const failingStepError = { ...failing, steps: failing.steps.map((step) => ({ ...step, error: `1 console problem(s), first on lobby: ${BRAND_PROBLEM}` })) };
  assert.equal(registry().judge(failingStepError).kind, "known-broken");
});

await test("a retry rescues a failure only by passing", () => {
  const breakages = registry();
  const first = judged(breakages, report("failed", { reason: "a check failed" }));
  const knownBroken = settleRetry(first, judged(breakages, report("failed", { problem: BRAND_PROBLEM })));
  assert.equal(knownBroken.status, "failed");
  assert.equal(knownBroken.knownBreakage, undefined);
  assert.match(knownBroken.reason ?? "", /^a check failed; the retry then failed with known breakage proxy-brand$/);
  assert.deepEqual(knownBroken.firstAttempt, attemptOf(first));
  const unbound = registry({ topologies: ["network"] });
  const pass = judged(unbound, report("passed"));
  assert.deepEqual(settleRetry(judged(unbound, report("failed", { reason: "a check failed" })), pass), { ...pass, firstAttempt: attemptOf(first) });
  const other = judged(breakages, report("failed", { reason: "another check failed" }));
  assert.deepEqual(settleRetry(first, other), { ...other, firstAttempt: attemptOf(first) });
  assert.deepEqual(settleRetry(first, judged(breakages, report("skipped", { reason: "needs a fresh instance" }))), { ...first, firstAttempt: attemptOf(first) });
  const gone = settleRetry(first, judged(breakages, report("passed")));
  assert.equal(gone.status, "failed");
  assert.match(gone.reason ?? "", /known breakage proxy-brand no longer happens/);
});

const RACE_LINE = "neoforge-26.4";
const RACE_PIN = { [`server:${RACE_LINE}`]: HARNESS_PINS({ kind: "server", line: RACE_LINE }) };

function raceRegistry(pinnedVersion?: PinnedVersion): KnownBreakages {
  return registry({ id: "loader-join-race", scenarios: "all", topologies: ["standalone"], lines: [RACE_LINE], pins: RACE_PIN, symptom: "Network Protocol Error$", effect: { kind: "join-race", retries: 3, console: "NetworkFilters\\.cleanIfNecessary" } }, pinnedVersion);
}

const RACE_TRACE = "\tat net.neoforged.neoforge.network.filters.NetworkFilters.cleanIfNecessary(NetworkFilters.java:63)";

const RACE_PROBLEM = { server: "paper", ts: "", level: "ERROR", message: "Failed to handle packet", trace: [RACE_TRACE] };

function raceReport(status: ScenarioReport["status"], retries: number, options: { reason?: string; pairedRefusal?: boolean; earlierRefusals?: boolean } = {}): ScenarioReport {
  const knownOccurrences = Array.from({ length: retries }, (_, index) => ({ breakage: "loader-join-race", detail: `Bot${String(index)} refused: Network Protocol Error` }));
  const base = report(status, { topology: "standalone", line: RACE_LINE, ...(options.reason === undefined ? {} : { reason: options.reason }) });
  const knownProblems = options.pairedRefusal === true || options.earlierRefusals === true ? [RACE_PROBLEM] : [];
  return {
    ...base,
    steps: base.steps.map((step) => ({ ...step, knownProblems, ...(options.pairedRefusal === true ? { pairedRefusal: RACE_PROBLEM } : {}) })),
    knownOccurrences,
  };
}

await test("a server build pin follows the loader build the run chose", () => {
  const fabricLine = "fabric-26.4";
  const pin = HARNESS_PINS({ kind: "server", line: fabricLine }, { line: fabricLine, fabricLoader: "0.99.0" });
  assert.equal(pin, "0.99.0");
  assert.notEqual(HARNESS_PINS({ kind: "server", line: fabricLine }), pin);
  assert.equal(HARNESS_PINS({ kind: "server", line: fabricLine }, { line: RACE_LINE, fabricLoader: "0.99.0" }), HARNESS_PINS({ kind: "server", line: fabricLine }));
});

await test("a server build pin binds an entry to the loader build of its line", () => {
  assert.ok(raceRegistry().joinRace("smoke", "standalone", RACE_LINE, () => undefined) !== null);
  assert.equal(raceRegistry((key) => `${HARNESS_PINS(key)}-next`).joinRace("smoke", "standalone", RACE_LINE, () => undefined), null);
  assert.equal(raceRegistry().joinRace("smoke", "network", RACE_LINE, () => undefined), null);
});

await test("a join race hands bots its symptoms and records every occurrence", () => {
  const recorded: string[] = [];
  const race = raceRegistry().joinRace("ban-kick", "standalone", RACE_LINE, (occurrence) => recorded.push(`${occurrence.breakage}: ${occurrence.detail}`));
  assert.ok(race !== null);
  assert.equal(race.retries, 3);
  assert.ok(race.symptom.test("Bot0 could not join: Network Protocol Error"));
  assert.ok(!race.symptom.test("You are banned"));
  assert.ok(race.console.test("at net.neoforged.neoforge.network.filters.NetworkFilters.cleanIfNecessary(NetworkFilters.java:63)"));
  race.occurred("Bot0 refused: Network Protocol Error");
  assert.deepEqual(recorded, ["loader-join-race: Bot0 refused: Network Protocol Error"]);
});

await test("a pass while the race occurred is counted apart and never as a clean pass", () => {
  const judgement = raceRegistry().judge(raceReport("passed", 2));
  assert.equal(judgement.kind, "known-race");
  assert.equal(judgement.status, "passed");
  assert.match(judgement.reason, /known breakage loader-join-race occurred 2 time\(s\): Bot0 refused: Network Protocol Error; Bot1 refused/);
  assert.ok(!worthRetrying(judged(raceRegistry(), raceReport("passed", 2))));
});

await test("a join race that did not happen in a run is not reported gone, and one out of retries is known broken only when its last refusal carries the server's signature", () => {
  const refused = "Bot3 could not join: Network Protocol Error";
  assert.equal(raceRegistry().judge(raceReport("passed", 0)).kind, "as-run");
  assert.equal(raceRegistry().judge(raceReport("failed", 3, { reason: refused, pairedRefusal: true })).kind, "known-broken");
  assert.equal(raceRegistry().judge(raceReport("failed", 3, { reason: refused })).kind, "as-run");
  assert.equal(raceRegistry().judge(raceReport("failed", 3, { reason: refused, earlierRefusals: true })).kind, "as-run");
  assert.equal(raceRegistry().judge(raceReport("failed", 1, { reason: "Bot3 could not join: You are banned", pairedRefusal: true })).kind, "as-run");
});

await test("all scenarios and overlapping races are refused where they would hide results", () => {
  assert.throws(() => registry({ scenarios: "all" }), /only a join-race entry may/);
  const race = { scenarios: "all", topologies: ["standalone"], lines: [RACE_LINE], pins: RACE_PIN, effect: { kind: "join-race", retries: 1, console: "x" } };
  assert.throws(() => KnownBreakages.parse([entry({ ...race, id: "first-race" }), entry({ ...race, id: "second-race", scenarios: ["smoke"] })], NAMES), /cover the same scenario, topology, and line/);
});

await test("a stale failure entry is reported gone even when a join race occurred in the same run", () => {
  const stale = entry({ id: "stale-failure", topologies: ["standalone"], lines: [RACE_LINE] });
  const race = entry({ id: "loader-join-race", scenarios: "all", topologies: ["standalone"], lines: [RACE_LINE], pins: RACE_PIN, symptom: "Network Protocol Error$", effect: { kind: "join-race", retries: 3, console: "x" } });
  assert.equal(KnownBreakages.parse([stale, race], NAMES).judge(raceReport("passed", 1)).kind, "breakage-gone");
});

await test("a known breakage on the retry of an inconclusive run leaves it inconclusive", () => {
  const first: SuiteResult = { scenario: "smoke", status: "inconclusive", reason: "contended" };
  const retry = judged(raceRegistry(), raceReport("failed", 3, { reason: "Bot3 could not join: Network Protocol Error", pairedRefusal: true }));
  assert.equal(retry.status, "known-broken");
  assert.deepEqual(settleRetry(first, retry), { ...first, firstAttempt: attemptOf(first) });
});

await test("an inconclusive run is retried and stays inconclusive only when the retry is too", () => {
  const unbound = registry({ topologies: ["network"] });
  const run = report("inconclusive", { reason: "the host was contended" });
  assert.deepEqual(unbound.judge(run), { kind: "as-run", status: "inconclusive", reason: "the host was contended" });
  const inconclusive = judged(unbound, run);
  assert.equal(worthRetrying(inconclusive), true);
  assert.equal(worthRetrying(judged(unbound, report("skipped"))), false);
  const again = judged(unbound, report("inconclusive", { reason: "still contended" }));
  assert.deepEqual(settleRetry(inconclusive, again), { ...again, firstAttempt: attemptOf(inconclusive) });
  assert.equal(settleRetry(inconclusive, judged(unbound, report("passed"))).status, "passed");
  const overBudget = judged(unbound, report("failed", { reason: "over budget on a quiet host" }));
  assert.deepEqual(settleRetry(inconclusive, overBudget), { ...overBudget, firstAttempt: attemptOf(inconclusive) });
});

await test("an inconclusive retry never rescues a failure", () => {
  const unbound = registry({ topologies: ["network"] });
  const failed = judged(unbound, report("failed", { reason: "over budget on a quiet host" }));
  const settled = settleRetry(failed, judged(unbound, report("inconclusive", { reason: "the host was contended" })));
  assert.deepEqual(settled, { ...failed, firstAttempt: attemptOf(failed) });
});

await test("known breakages never claim an inconclusive run", () => {
  assert.equal(registry().judge(report("inconclusive", { reason: BRAND_PROBLEM })).kind, "as-run");
});

await test("a run with several failed steps is known broken only when each of them shows the symptom", () => {
  const known = report("failed", { problem: BRAND_PROBLEM });
  const other = report("failed", { problem: "java.lang.NullPointerException" });
  const late = `step "a player joins" failed: 1 console problem(s) right after the step, first on lobby: ${BRAND_PROBLEM}`;
  assert.equal(registry().judge({ ...known, reason: late, steps: [...known.steps, ...known.steps] }).kind, "known-broken");
  assert.equal(registry().judge({ ...known, reason: late, steps: [...known.steps, ...other.steps] }).kind, "as-run");
  assert.equal(registry().judge({ ...known, reason: late, steps: [...other.steps, ...known.steps] }).kind, "as-run");
});
