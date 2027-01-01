import { getOption, type DescField } from '@bufbuild/protobuf';
import { field as validateRules, type FieldRules } from '@proto/buf/validate/validate_pb.ts';
import type { WholeNumberRange } from '@/lib/whole-number.ts';

function rulesOf(field: DescField): FieldRules['type'] {
  return getOption(field, validateRules).type;
}

function missing(field: DescField, rule: string): Error {
  return new Error(`${field.parent.typeName}.${field.name} declares no ${rule} rule`);
}

function maxLengthIn(rules: FieldRules['type'] | undefined): number | null {
  return rules?.case === 'string' && rules.value.maxLen > 0n ? Number(rules.value.maxLen) : null;
}

export function maxLengthOf(field: DescField): number {
  const maxLength = maxLengthIn(rulesOf(field));
  if (maxLength === null) throw missing(field, 'max_len');
  return maxLength;
}

export function patternOf(field: DescField): RegExp {
  const rules = rulesOf(field);
  if (rules.case !== 'string' || rules.value.pattern === '') throw missing(field, 'pattern');
  return new RegExp(rules.value.pattern, 'u');
}

export function maxItemsOf(field: DescField): number {
  const rules = rulesOf(field);
  if (rules.case !== 'repeated' || rules.value.maxItems === 0n) throw missing(field, 'max_items');
  return Number(rules.value.maxItems);
}

export function maxItemLengthOf(field: DescField): number {
  const rules = rulesOf(field);
  const maxLength = rules.case === 'repeated' ? maxLengthIn(rules.value.items?.type) : null;
  if (maxLength === null) throw missing(field, 'items max_len');
  return maxLength;
}

export function inclusiveRangeOf(field: DescField): WholeNumberRange {
  const rules = rulesOf(field);
  if (rules.case === 'int32' || rules.case === 'uint32' || rules.case === 'int64') {
    const { greaterThan, lessThan } = rules.value;
    if (greaterThan.case === 'gte' && lessThan.case === 'lte') {
      return { min: Number(greaterThan.value), max: Number(lessThan.value) };
    }
  }
  throw missing(field, 'gte and lte');
}

export function maxNumberOf(field: DescField): number {
  const rules = rulesOf(field);
  if (rules.case !== 'double' || rules.value.lessThan.case !== 'lte') throw missing(field, 'lte');
  return rules.value.lessThan.value;
}
