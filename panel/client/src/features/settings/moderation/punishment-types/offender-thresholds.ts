import type { WholeNumberRange } from '@/lib/whole-number.ts';

export interface OffenderPointThresholds {
  medium: number;
  habitual: number;
}

const POINTS_MIN = 1;
const POINTS_MAX = 10_000;

export const MEDIUM_POINTS_RANGE: WholeNumberRange = { min: POINTS_MIN, max: POINTS_MAX - 1 };
export const HABITUAL_POINTS_RANGE: WholeNumberRange = { min: POINTS_MIN + 1, max: POINTS_MAX };
export const POINT_EXPIRY_MONTHS_RANGE: WholeNumberRange = { min: 1, max: 60 };

export function withMediumThreshold(thresholds: OffenderPointThresholds, medium: number): OffenderPointThresholds {
  return { medium, habitual: Math.max(thresholds.habitual, medium + 1) };
}

export function withHabitualThreshold(thresholds: OffenderPointThresholds, habitual: number): OffenderPointThresholds {
  return { medium: Math.min(thresholds.medium, habitual - 1), habitual };
}
