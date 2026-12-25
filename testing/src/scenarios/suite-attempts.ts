import { throwIfCancelled } from "../lib/cancellation";
import type { Logger } from "../lib/log";
import { claimedStart } from "./claimed-start";
import type { Scenario } from "./framework";
import { isFlaky, settleRetry, worthRetrying, type SuiteResult } from "./suite-summary";

export type Attempt = (scenario: Scenario) => Promise<SuiteResult>;

export interface SuiteAttempts {
  scenarios: readonly Scenario[];
  claim: boolean;
  retryFailed: boolean;
}

async function settledResult(scenario: Scenario, retryFailed: boolean, attempt: Attempt, logger: Logger): Promise<SuiteResult> {
  throwIfCancelled();
  const first = await attempt(scenario);
  if (!worthRetrying(first) || !retryFailed) return first;
  logger.warn(`${scenario.name} ${first.status} (${first.reason ?? "no reason"}); running it once more`);
  throwIfCancelled();
  return settleRetry(first, await attempt(scenario));
}

export async function runAttempts(suite: SuiteAttempts, attempt: Attempt, logger: Logger, results: SuiteResult[]): Promise<void> {
  if (suite.claim) {
    const start = await settledResult(claimedStart, false, attempt, logger);
    if (start.status !== "passed" || isFlaky(start)) results.push(start);
  }
  for (const scenario of suite.scenarios) results.push(await settledResult(scenario, suite.retryFailed, attempt, logger));
}
