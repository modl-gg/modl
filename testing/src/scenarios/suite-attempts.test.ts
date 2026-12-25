import assert from "node:assert/strict";
import test from "node:test";
import { setImmediate } from "node:timers/promises";
import { createLogger } from "../lib/log";
import { claimedStart } from "./claimed-start";
import { smoke } from "./smoke";
import { runAttempts, type SuiteAttempts } from "./suite-attempts";
import { suiteVerdict, type SuiteResult, type SuiteStatus } from "./suite-summary";

const logger = createLogger("suite-attempts-test");
const CONSOLE_PROBLEM = "1 console problem(s)";
const CLAIMED: SuiteAttempts = { scenarios: [smoke], claim: true, retryFailed: true };

interface Run {
  ran: string[];
  results: SuiteResult[];
  ok: boolean;
}

async function run(suite: SuiteAttempts, firstStatuses: Readonly<Record<string, SuiteStatus>>): Promise<Run> {
  const ran: string[] = [];
  const results: SuiteResult[] = [];
  await runAttempts(suite, async ({ name }) => {
    await setImmediate();
    const status = ran.includes(name) ? "passed" : (firstStatuses[name] ?? "passed");
    ran.push(name);
    return status === "passed" ? { scenario: name, status } : { scenario: name, status, reason: CONSOLE_PROBLEM };
  }, logger, results);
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
