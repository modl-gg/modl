import type { OperatorLimitId, OperatorLimitSetting } from '@/features/settings/system/operations';
import { wholeNumberInRange } from '@/lib/whole-number';

export type LimitDrafts = Partial<Record<OperatorLimitId, string>>;

export function limitDraftsOf(limits: readonly OperatorLimitSetting[]): LimitDrafts {
  return Object.fromEntries(limits.filter((limit) => !limit.managed).map((limit) => [limit.id, String(limit.value)]));
}

export function changedLimitValues(drafts: LimitDrafts, limits: readonly OperatorLimitSetting[]): Partial<Record<OperatorLimitId, number>> | null {
  const values: Partial<Record<OperatorLimitId, number>> = {};
  for (const limit of limits) {
    if (limit.managed) continue;
    const value = wholeNumberInRange(drafts[limit.id] ?? String(limit.value), limit);
    if (value === null) return null;
    if (value !== limit.value) values[limit.id] = value;
  }
  return values;
}
