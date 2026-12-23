import { getOption, type DescField } from '@bufbuild/protobuf';
import { ReplaySettingsSchema } from '@proto/modl/v1/replay_pb.ts';
import { field as validateRules } from '@proto/buf/validate/validate_pb.ts';
import type { WholeNumberRange } from './whole-number.ts';

export type ReplayNumberSetting = 'windowSeconds' | 'radiusBlocks' | 'memoryBudgetMb';

function inclusiveRangeOf(descriptor: DescField): WholeNumberRange {
  const rules = getOption(descriptor, validateRules).type;
  if (rules.case !== 'uint32') throw new Error(`${descriptor.name} has no uint32 rules`);
  const { greaterThan, lessThan } = rules.value;
  if (greaterThan.case !== 'gte' || lessThan.case !== 'lte') throw new Error(`${descriptor.name} has no inclusive range`);
  return { min: greaterThan.value, max: lessThan.value };
}

function maxLengthOf(descriptor: DescField): number {
  const rules = getOption(descriptor, validateRules).type;
  if (rules.case !== 'string') throw new Error(`${descriptor.name} has no string rules`);
  return Number(rules.value.maxLen);
}

export const REPLAY_SETTING_RANGES: Readonly<Record<ReplayNumberSetting, WholeNumberRange>> = {
  windowSeconds: inclusiveRangeOf(ReplaySettingsSchema.field.windowSeconds),
  radiusBlocks: inclusiveRangeOf(ReplaySettingsSchema.field.radiusBlocks),
  memoryBudgetMb: inclusiveRangeOf(ReplaySettingsSchema.field.memoryBudgetMb),
};

export const ANTICHEAT_NAME_MAX_LENGTH = maxLengthOf(ReplaySettingsSchema.field.anticheatName);
