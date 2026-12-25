import type { DurationSetting, OffenseDurations } from './punishment-durations.ts';
import { wholeNumberInRange, type WholeNumberRange } from './whole-number.ts';

export const DURATION_VALUE_RANGE: WholeNumberRange = { min: 0, max: 100_000_000 };

export const PUNISHMENT_POINTS_RANGE: WholeNumberRange = { min: 0, max: 1000 };

export const PUNISHMENT_TYPE_NAME_MAX_LENGTH = 64;

export function wholeNumberInputValue(text: string, range: WholeNumberRange): number | null {
  if (text.trim() === '') return 0;
  return wholeNumberInRange(text, range);
}

export function isPermanentDuration(setting: DurationSetting): boolean {
  return setting.type === 'permanent mute' || setting.type === 'permanent ban';
}

export function hasLength(setting: DurationSetting): boolean {
  return isPermanentDuration(setting) || setting.value >= 1;
}

export function hasEnforceableLength(setting: DurationSetting): boolean {
  return setting.type !== null && hasLength(setting);
}

export function allHaveEnforceableLength(sets: readonly OffenseDurations[]): boolean {
  return sets.every((set) => hasEnforceableLength(set.first) && hasEnforceableLength(set.medium) && hasEnforceableLength(set.habitual));
}

export function isValidPunishmentTypeName(name: string): boolean {
  const trimmed = name.trim();
  return trimmed !== '' && trimmed.length <= PUNISHMENT_TYPE_NAME_MAX_LENGTH;
}
