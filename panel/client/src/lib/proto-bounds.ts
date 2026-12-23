import { getOption, type DescField } from '@bufbuild/protobuf';
import { field as validateRules } from '@proto/buf/validate/validate_pb.ts';
import type { WholeNumberRange } from './whole-number.ts';

export function inclusiveRangeOf(descriptor: DescField): WholeNumberRange {
  const rules = getOption(descriptor, validateRules).type;
  if (rules.case !== 'uint32' && rules.case !== 'int32') throw new Error(`${descriptor.name} has no whole number rules`);
  const { greaterThan, lessThan } = rules.value;
  if (greaterThan.case !== 'gte' || lessThan.case !== 'lte') throw new Error(`${descriptor.name} has no inclusive range`);
  return { min: greaterThan.value, max: lessThan.value };
}

export function maxLengthOf(descriptor: DescField): number {
  const rules = getOption(descriptor, validateRules).type;
  if (rules.case !== 'string') throw new Error(`${descriptor.name} has no string rules`);
  return Number(rules.value.maxLen);
}
