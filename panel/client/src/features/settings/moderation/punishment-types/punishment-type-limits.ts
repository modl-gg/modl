import { DurationDetailSchema } from '@proto/modl/v1/settings_pb.ts';
import { PUNISHMENT_TYPE_LIMITS } from '../../limits.ts';
import { inclusiveRangeOf } from '@/api/proto-bounds.ts';
import type { DurationSetting, OffenseDurations } from '@/features/punishment/punishment-durations.ts';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number.ts';

export const DURATION_VALUE_RANGE: WholeNumberRange = inclusiveRangeOf(DurationDetailSchema.field.value);

export const PUNISHMENT_POINTS_RANGE: WholeNumberRange = { min: 0, max: 1000 };

export const PUNISHMENT_TYPE_NAME_MAX_LENGTH = PUNISHMENT_TYPE_LIMITS.nameLength;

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
  return trimmed !== '' && Array.from(trimmed).length <= PUNISHMENT_TYPE_NAME_MAX_LENGTH;
}
