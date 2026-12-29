import { ReplaySettingsSchema } from '@proto/modl/v1/replay_pb.ts';
import { inclusiveRangeOf, maxLengthOf } from '@/api/proto-bounds.ts';
import type { WholeNumberRange } from '@/lib/whole-number.ts';

export type ReplayNumberSetting = 'windowSeconds' | 'radiusBlocks' | 'memoryBudgetMb';

export const REPLAY_SETTING_RANGES: Readonly<Record<ReplayNumberSetting, WholeNumberRange>> = {
  windowSeconds: inclusiveRangeOf(ReplaySettingsSchema.field.windowSeconds),
  radiusBlocks: inclusiveRangeOf(ReplaySettingsSchema.field.radiusBlocks),
  memoryBudgetMb: inclusiveRangeOf(ReplaySettingsSchema.field.memoryBudgetMb),
};

export const ANTICHEAT_NAME_MAX_LENGTH = maxLengthOf(ReplaySettingsSchema.field.anticheatName);
