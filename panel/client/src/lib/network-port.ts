import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';

export const PORT_RANGE: WholeNumberRange = { min: 1, max: 65_535 };

export function portOf(text: string): number | null {
  return wholeNumberInRange(text, PORT_RANGE);
}
