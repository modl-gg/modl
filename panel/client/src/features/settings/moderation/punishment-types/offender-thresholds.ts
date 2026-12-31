import { CategoryThresholdsSchema } from '@proto/modl/v1/settings_pb.ts';
import { inclusiveRangeOf } from '@/api/proto-bounds.ts';

export interface OffenderPointThresholds {
  medium: number;
  habitual: number;
}

export const MEDIUM_POINTS_RANGE = inclusiveRangeOf(CategoryThresholdsSchema.field.medium);
export const HABITUAL_POINTS_RANGE = inclusiveRangeOf(CategoryThresholdsSchema.field.habitual);
export const POINT_EXPIRY_MONTHS_RANGE = inclusiveRangeOf(CategoryThresholdsSchema.field.pointExpiryMonths);

export function withMediumThreshold(thresholds: OffenderPointThresholds, medium: number): OffenderPointThresholds {
  return { medium, habitual: Math.max(thresholds.habitual, medium + 1) };
}

export function withHabitualThreshold(thresholds: OffenderPointThresholds, habitual: number): OffenderPointThresholds {
  return { medium: Math.min(thresholds.medium, habitual - 1), habitual };
}
