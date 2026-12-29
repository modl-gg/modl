import type { ScenarioContext } from "../framework/framework";

export interface Recovery {
  recovered: boolean;
}

export interface RestorePlan {
  step: string;
  restore: () => Promise<void>;
  timeoutMs: number;
}

export async function withRecovery(t: Pick<ScenarioContext, "step">, plan: RestorePlan, body: (recovery: Recovery) => Promise<void>): Promise<void> {
  const recovery: Recovery = { recovered: false };
  try {
    await body(recovery);
  } finally {
    if (!recovery.recovered) await t.step(plan.step, plan.restore, { timeoutMs: plan.timeoutMs, allowConsoleErrors: true });
  }
}
