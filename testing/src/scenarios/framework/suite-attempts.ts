import { throwIfCancelled } from "../../lib/cancellation";
import type { Logger } from "../../lib/log";
import { claimedStart } from "./claimed-start";
import { cleanHandover } from "./clean-handover";
import type { Scenario } from "./framework";
import { isFlaky, settleRetry, worthRetrying, type SuiteResult } from "./suite-summary";

export type Attempt = (scenario: Scenario) => Promise<SuiteResult>;

export interface SuiteAttempts {
  scenarios: readonly Scenario[];
  claim: boolean;
  retryFailed: boolean;
  leftRunning: boolean;
}

export interface SuiteServers {
  diedServers(): Promise<readonly string[]>;
  owedRestarts(): readonly string[];
}

export const SERVERS_STILL_RUNNING = "servers-still-running";

const DOUBLE_FAILURES_BEFORE_NO_RETRY = 3;

async function settledResult(scenario: Scenario, retryFailed: boolean, attempt: Attempt, logger: Logger): Promise<SuiteResult> {
  throwIfCancelled();
  const first = await attempt(scenario);
  if (!worthRetrying(first) || !retryFailed) return first;
  logger.warn(`${scenario.name} ${first.status} (${first.reason ?? "no reason"}); running it once more`);
  throwIfCancelled();
  return settleRetry(first, await attempt(scenario));
}

async function listUnlessClean(scenario: Scenario, attempt: Attempt, logger: Logger, results: SuiteResult[]): Promise<void> {
  const result = await settledResult(scenario, false, attempt, logger);
  if (result.status !== "passed" || isFlaky(result)) results.push(result);
}

function failedTwice(result: SuiteResult): boolean {
  return result.status === "failed" && result.firstAttempt !== undefined;
}

function doubleFailuresAfter(before: number, result: SuiteResult): number {
  if (result.status === "passed") return 0;
  return failedTwice(result) ? before + 1 : before;
}

async function runInOrder(suite: SuiteAttempts, attempt: Attempt, servers: SuiteServers, logger: Logger, results: SuiteResult[]): Promise<void> {
  let doubleFailures = 0;
  for (const [index, scenario] of suite.scenarios.entries()) {
    const died = index === 0 ? [] : await servers.diedServers();
    if (died.length > 0) {
      const reason = `not run: ${died.join(", ")}`;
      const notRun = suite.scenarios.slice(index);
      logger.error(`${died.join(", ")}; ${String(notRun.length)} scenario(s) are not run`);
      results.push(...notRun.map(({ name }): SuiteResult => ({ scenario: name, status: "failed", reason })));
      return;
    }
    const retried = suite.retryFailed && doubleFailures < DOUBLE_FAILURES_BEFORE_NO_RETRY;
    const result = await settledResult(scenario, retried, attempt, logger);
    results.push(result);
    doubleFailures = doubleFailuresAfter(doubleFailures, result);
    if (failedTwice(result) && doubleFailures === DOUBLE_FAILURES_BEFORE_NO_RETRY) {
      logger.warn(`${String(doubleFailures)} scenarios failed twice without a pass between them; no second attempts until a scenario passes`);
    }
  }
  const diedLast = await servers.diedServers();
  if (diedLast.length === 0) return;
  const reason = `${diedLast.join(", ")} during or right after the last scenario`;
  logger.error(reason);
  results.push({ scenario: SERVERS_STILL_RUNNING, status: "failed", reason });
}

export async function runAttempts(suite: SuiteAttempts, attempt: Attempt, servers: SuiteServers, logger: Logger, results: SuiteResult[]): Promise<void> {
  if (suite.claim) await listUnlessClean(claimedStart, attempt, logger, results);
  await runInOrder(suite, attempt, servers, logger, results);
  if (suite.leftRunning && servers.owedRestarts().length > 0) await listUnlessClean(cleanHandover, attempt, logger, results);
}
