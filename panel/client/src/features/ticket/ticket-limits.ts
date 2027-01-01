import { AddNoteRequestSchema, AddReplyRequestSchema, CreateTicketRequestSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { QuickResponseActionSchema } from '@proto/modl/v1/settings_pb.ts';
import { maxLengthOf, patternOf } from '@/api/proto-bounds.ts';

export const MESSAGE_MAX_LENGTH = maxLengthOf(AddReplyRequestSchema.field.content);

export const QUICK_REPLY_MAX_LENGTH = maxLengthOf(QuickResponseActionSchema.field.message);

export const NOTE_TEXT_MAX_LENGTH = maxLengthOf(AddNoteRequestSchema.field.text);

export const SUBJECT_MAX_LENGTH = maxLengthOf(CreateTicketRequestSchema.field.subject);

export const CREATOR_NAME_MAX_LENGTH = maxLengthOf(CreateTicketRequestSchema.field.creatorName);

const CREATOR_NAME = patternOf(CreateTicketRequestSchema.field.creatorName);

export function isValidCreatorName(name: string): boolean {
  return CREATOR_NAME.test(name);
}

export const SEARCH_TEXT_MAX_LENGTH = 256;

export const FILTER_VALUES_MAX = 50;
