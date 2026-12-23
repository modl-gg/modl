import { getOption, type DescField } from '@bufbuild/protobuf';
import { field as fieldRules, type FieldRules } from '@proto/buf/validate/validate_pb.ts';
import {
  SubmitReplayLabelsRequest_ReplayLabel_CheatDetailSchema,
  SubmitReplayLabelsRequest_ReplayLabelSchema,
  SubmitReplayLabelsRequestSchema,
} from '@proto/modl/v1/replay_panel_pb.ts';
import { LabelSchema, PatchGeneralSettingsRequestSchema, PatchTicketLabelSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { AddNoteRequestSchema, CreateTicketRequestSchema } from '@proto/modl/v1/ticket_panel_pb.ts';

function rulesOf(field: DescField): FieldRules['type'] {
  return getOption(field, fieldRules).type;
}

function missing(field: DescField, rule: string): Error {
  return new Error(`${field.parent.typeName}.${field.name} declares no ${rule} rule`);
}

function maxLength(field: DescField): number {
  const rules = rulesOf(field);
  if (rules.case !== 'string' || rules.value.maxLen === 0n) {
    throw missing(field, 'max_len');
  }
  return Number(rules.value.maxLen);
}

function maxItems(field: DescField): number {
  const rules = rulesOf(field);
  if (rules.case !== 'repeated' || rules.value.maxItems === 0n) {
    throw missing(field, 'max_items');
  }
  return Number(rules.value.maxItems);
}

function int32Range(field: DescField): { readonly min: number; readonly max: number } {
  const rules = rulesOf(field);
  if (rules.case !== 'int32' || rules.value.greaterThan.case !== 'gte' || rules.value.lessThan.case !== 'lte') {
    throw missing(field, 'gte and lte');
  }
  return { min: rules.value.greaterThan.value, max: rules.value.lessThan.value };
}

export const REPLAY_LABEL_LIMITS = {
  players: maxItems(SubmitReplayLabelsRequestSchema.field.players),
  notesLength: maxLength(SubmitReplayLabelsRequest_ReplayLabelSchema.field.notes),
  confidence: int32Range(SubmitReplayLabelsRequest_ReplayLabelSchema.field.confidence),
  rangesPerCheat: maxItems(SubmitReplayLabelsRequest_ReplayLabel_CheatDetailSchema.field.timeRanges),
} as const;

export const TICKET_LABEL_LIMITS = {
  labels: maxItems(PatchTicketLabelSettingsRequestSchema.field.labels),
  nameLength: maxLength(LabelSchema.field.name),
  descriptionLength: maxLength(LabelSchema.field.description),
} as const;

export const SERVER_NAME_MAX_LENGTH = maxLength(PatchGeneralSettingsRequestSchema.field.serverDisplayName);

export const NOTE_TEXT_MAX_LENGTH = maxLength(AddNoteRequestSchema.field.text);

export const CREATOR_NAME_MAX_LENGTH = maxLength(CreateTicketRequestSchema.field.creatorName);
