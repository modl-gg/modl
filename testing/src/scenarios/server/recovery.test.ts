import assert from "node:assert/strict";
import test from "node:test";
import type { Awaitable } from "../../lib/util";
import { withRecovery, type Recovery } from "./recovery";

const RESTORE = "the server gets its key back";

class Steps {
  readonly ran: string[] = [];

  async step<T>(name: string, body: () => Awaitable<T>): Promise<T> {
    this.ran.push(name);
    return body();
  }
}

async function restoredAfter(body: (recovery: Recovery, steps: Steps) => Promise<void>): Promise<{ restored: number; failure: string | null; steps: string[] }> {
  const steps = new Steps();
  let restored = 0;
  const plan = {
    step: RESTORE,
    restore: async () => {
      restored += 1;
      return Promise.resolve();
    },
    timeoutMs: 1,
  };
  const failure = await withRecovery(steps, plan, async (recovery) => body(recovery, steps)).then(() => null, (error: unknown) => String(error));
  return { restored, failure, steps: steps.ran };
}

await test("a body that recovered by itself is not restored", async () => {
  const outcome = await restoredAfter(async (recovery) => {
    recovery.recovered = true;
    return Promise.resolve();
  });
  assert.deepEqual(outcome, { restored: 0, failure: null, steps: [] });
});

await test("a body that ends without recovering is restored in its own step", async () => {
  assert.deepEqual(await restoredAfter(async () => Promise.resolve()), { restored: 1, failure: null, steps: [RESTORE] });
});

await test("a failure before the recovery is restored and still reported", async () => {
  const outcome = await restoredAfter(async (recovery, steps) => {
    await steps.step("the server connects", async () => Promise.reject(new Error("no connection")));
    recovery.recovered = true;
  });
  assert.deepEqual(outcome, { restored: 1, failure: "Error: no connection", steps: ["the server connects", RESTORE] });
});

await test("a failure after the recovery is reported without a restore", async () => {
  const outcome = await restoredAfter(async (recovery) => {
    recovery.recovered = true;
    return Promise.reject(new Error("the notice is missing"));
  });
  assert.deepEqual(outcome, { restored: 0, failure: "Error: the notice is missing", steps: [] });
});
