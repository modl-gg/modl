import { wholeNumberInRange, type WholeNumberRange } from './whole-number.ts';

export const DURATION_VALUE_RANGE: WholeNumberRange = { min: 0, max: 100_000_000 };

export const PUNISHMENT_POINTS_RANGE: WholeNumberRange = { min: 0, max: 1000 };

export const PUNISHMENT_TYPE_NAME_MAX_LENGTH = 64;

export function wholeNumberInputValue(text: string, range: WholeNumberRange): number | null {
  if (text.trim() === '') return 0;
  return wholeNumberInRange(text, range);
}

export function isValidPunishmentTypeName(name: string): boolean {
  const trimmed = name.trim();
  return trimmed !== '' && trimmed.length <= PUNISHMENT_TYPE_NAME_MAX_LENGTH;
}
