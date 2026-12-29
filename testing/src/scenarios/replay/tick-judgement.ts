import { oftenContended, type CpuLoad } from "../../lib/docker/host-cpu";

export const TICK_MS = 50;
const MSPT_BUDGET_SHARE_OF_TICK = 0.05;

export interface TickPass {
  medianBusyMs: number;
  roundCpu: readonly CpuLoad[];
}

export type TickJudgement =
  | { kind: "inconclusive"; budgetMs: number }
  | { kind: "measured"; budgetMs: number; withinBudget: boolean; keepsTickRate: boolean };

export function judgeTicks(off: TickPass, on: TickPass): TickJudgement {
  const budgetMs = off.medianBusyMs + TICK_MS * MSPT_BUDGET_SHARE_OF_TICK;
  if (oftenContended(off.roundCpu) || oftenContended(on.roundCpu)) return { kind: "inconclusive", budgetMs };
  return { kind: "measured", budgetMs, withinBudget: on.medianBusyMs <= budgetMs, keepsTickRate: on.medianBusyMs < TICK_MS };
}
