const DIGITS_ONLY = /^\d+$/;

export interface WholeNumberRange {
  readonly min: number;
  readonly max: number;
}

export function wholeNumberOf(text: string): number {
  const trimmed = text.trim();
  return DIGITS_ONLY.test(trimmed) ? Number(trimmed) : Number.NaN;
}

export function inRange(value: number, range: WholeNumberRange): boolean {
  return Number.isSafeInteger(value) && value >= range.min && value <= range.max;
}

export function clampedTo(value: number, range: WholeNumberRange): number {
  if (inRange(value, range)) return value;
  return Number.isFinite(value) && value > range.max ? range.max : range.min;
}

export function wholeNumberInRange(text: string, range: WholeNumberRange): number | null {
  const value = wholeNumberOf(text);
  return inRange(value, range) ? value : null;
}

export function positiveWholeNumberOf(text: string): number | null {
  return wholeNumberInRange(text, { min: 1, max: Number.MAX_SAFE_INTEGER });
}
