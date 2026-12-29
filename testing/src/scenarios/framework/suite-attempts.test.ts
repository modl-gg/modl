import assert from "node:assert/strict";
import test from "node:test";
import { setImmediate } from "node:timers/promises";
import { createLogger } from "../../lib/log";
import { alts } from "../punishment/alts";
import { banKick } from "../punishment/ban-kick";
import { claimedStart } from "./claimed-start";
import { cleanHandover } from "./clean-handover";
import { gui } from "../staff/gui";
import { report } from "../staff/report";
import type { Scenario } from "./framework";
import { smoke } from "../server/smoke";
import { runAttempts, SERVERS_STILL_RUNNING, type SuiteAttempts, type SuiteServers } from "./suite-attempts";
import { suiteVerdict, type SuiteResult, type SuiteStatus } from "./suite-summary";

const logger = createLogger("suite-attempts-test");
const CONSOLE_PROBLEM = "1 console problem(s)";
const CLAIMED: SuiteAttempts = { scenarios: [smoke], claim: true, retryFailed: true, leftRunning: false };
const HEALTHY: SuiteServers = { diedServers: async () => Promise.resolve([]), owedRestarts: () => [] };

interface Run {
  ran: string[];
  results: SuiteResult[];
  ok: boolean;
}

async function run(suite: SuiteAttempts, firstStatuses: Readonly<Record<string, SuiteStatus>>): Promise<Run> {
  return runWith(suite, HEALTHY, ({ name }, ran) => (ran.includes(name) ? "passed" : (firstStatuses[name] ?? "passed")));
}

async function runWith(suite: SuiteAttempts, servers: SuiteServers, statusOf: (scenario: Scenario, ran: readonly string[]) => SuiteStatus): Promise<Run> {
  const ran: string[] = [];
  const results: SuiteResult[] = [];
  await runAttempts(suite, async (scenario) => {
    await setImmediate();
    const { name } = scenario;
    const status = statusOf(scenario, ran);
    ran.push(name);
    return status === "passed" ? { scenario: name, status } : { scenario: name, status, reason: CONSOLE_PROBLEM };
  }, servers, logger, results);
  return { ran, results, ok: suiteVerdict(results, null, { clean: true }).ok };
}

await test("a console problem while the servers connect fails the suite, since a second attempt would connect nothing", async () => {
  const { ran, results, ok } = await run(CLAIMED, { [claimedStart.name]: "failed" });
  assert.deepEqual(ran, [claimedStart.name, smoke.name]);
  assert.deepEqual(results, [{ scenario: claimedStart.name, status: "failed", reason: CONSOLE_PROBLEM }, { scenario: smoke.name, status: "passed" }]);
  assert.equal(ok, false);
});

await test("a clean start is not listed, and a failed scenario still runs once more", async () => {
  const { ran, results, ok } = await run(CLAIMED, { [smoke.name]: "failed" });
  assert.deepEqual(ran, [claimedStart.name, smoke.name, smoke.name]);
  assert.deepEqual(results.map(({ scenario, status, firstAttempt }) => [scenario, status, firstAttempt?.reason]), [[smoke.name, "passed", CONSOLE_PROBLEM]]);
  assert.equal(ok, true);
});

await test("without a claim or a retry each scenario runs exactly once", async () => {
  const { ran, ok } = await run({ ...CLAIMED, claim: false, retryFailed: false }, { [smoke.name]: "failed" });
  assert.deepEqual(ran, [smoke.name]);
  assert.equal(ok, false);
});

const SEVERAL: SuiteAttempts = { scenarios: [smoke, banKick, gui, report, alts], claim: false, retryFailed: true, leftRunning: false };

function names(...scenarios: readonly Scenario[]): string[] {
  return scenarios.map((scenario) => scenario.name);
}

await test("a server that died ends the suite, and every scenario after it is listed as not run", async () => {
  const died = "paper exited (code 137, OOM killed)";
  const checks: number[] = [];
  const servers: SuiteServers = {
    ...HEALTHY,
    diedServers: async () => {
      checks.push(checks.length);
      return Promise.resolve(checks.length < 2 ? [] : [died]);
    },
  };
  const { ran, results, ok } = await runWith(SEVERAL, servers, () => "passed");
  assert.deepEqual(ran, names(smoke, banKick));
  assert.deepEqual(results.slice(2), names(gui, report, alts).map((scenario) => ({ scenario, status: "failed", reason: `not run: ${died}` })));
  assert.equal(ok, false);
});

await test("a server that died during the last scenario fails the suite, although every scenario passed", async () => {
  const ran: string[] = [];
  const results: SuiteResult[] = [];
  const servers: SuiteServers = { ...HEALTHY, diedServers: async () => Promise.resolve(ran.length < 2 ? [] : ["proxy exited (code 137, OOM killed)"]) };
  await runAttempts({ ...SEVERAL, scenarios: [smoke, gui] }, async ({ name }) => {
    ran.push(name);
    return Promise.resolve({ scenario: name, status: "passed" });
  }, servers, logger, results);
  assert.deepEqual(results, [
    { scenario: smoke.name, status: "passed" },
    { scenario: gui.name, status: "passed" },
    { scenario: SERVERS_STILL_RUNNING, status: "failed", reason: "proxy exited (code 137, OOM killed) during or right after the last scenario" },
  ]);
  assert.equal(suiteVerdict(results, null, { clean: true }).ok, false);
});

await test("a scenario still gets its second attempt when a server died during the first one", async () => {
  const servers: SuiteServers = { ...HEALTHY, diedServers: async () => Promise.resolve(["paper exited (code 1)"]) };
  const { ran, results } = await runWith({ ...SEVERAL, scenarios: [smoke, gui] }, servers, ({ name }, before) => (before.includes(name) ? "passed" : "failed"));
  assert.deepEqual(ran, names(smoke, smoke));
  assert.deepEqual(results.map(({ scenario, status }) => [scenario, status]), [[smoke.name, "passed"], [gui.name, "failed"]]);
});

await test("after three scenarios failed twice in a row there is no second attempt until a scenario passes", async () => {
  const failing = names(smoke, banKick, gui, report);
  const { ran } = await runWith({ ...SEVERAL, scenarios: [smoke, banKick, gui, report, alts, smoke] }, HEALTHY, ({ name }) => (failing.includes(name) ? "failed" : "passed"));
  assert.deepEqual(ran, names(smoke, smoke, banKick, banKick, gui, gui, report, alts, smoke, smoke));
});

await test("a flaky pass between double failures keeps the second attempts on", async () => {
  const { ran } = await runWith(SEVERAL, HEALTHY, ({ name }, before) => (name === gui.name && before.includes(name) ? "passed" : "failed"));
  assert.deepEqual(ran, names(smoke, smoke, banKick, banKick, gui, gui, report, report, alts, alts));
});

await test("a skipped scenario neither counts as a double failure nor ends a row of them", async () => {
  const { ran } = await runWith(SEVERAL, HEALTHY, ({ name }) => (name === banKick.name ? "skipped" : "failed"));
  assert.deepEqual(ran, names(smoke, smoke, banKick, gui, gui, report, report, alts));
});

await test("a restart still owed at the end is settled only when the environment is left running", async () => {
  const owing: SuiteServers = { ...HEALTHY, owedRestarts: () => ["paper"] };
  const one: SuiteAttempts = { ...SEVERAL, scenarios: [smoke] };
  assert.deepEqual((await runWith(one, owing, () => "passed")).ran, names(smoke));
  const leftRunning = await runWith({ ...one, leftRunning: true }, owing, () => "passed");
  assert.deepEqual(leftRunning.ran, names(smoke, cleanHandover));
  assert.deepEqual(leftRunning.results.map(({ scenario }) => scenario), names(smoke));
  assert.deepEqual((await runWith({ ...one, leftRunning: true }, HEALTHY, () => "passed")).ran, names(smoke));
});

await test("an owed restart that fails at the end fails the suite and keeps the other results", async () => {
  const owing: SuiteServers = { ...HEALTHY, owedRestarts: () => ["paper"] };
  const { results, ok } = await runWith({ ...SEVERAL, scenarios: [smoke], leftRunning: true }, owing, ({ name }) => (name === cleanHandover.name ? "failed" : "passed"));
  assert.deepEqual(results.map(({ scenario, status }) => [scenario, status]), [[smoke.name, "passed"], [cleanHandover.name, "failed"]]);
  assert.equal(ok, false);
});
