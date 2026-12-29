import { AddNoteRequestSchema, CreateTicketRequestSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { maxLengthOf } from '@/api/proto-bounds.ts';

export const NOTE_TEXT_MAX_LENGTH = maxLengthOf(AddNoteRequestSchema.field.text);

export const CREATOR_NAME_MAX_LENGTH = maxLengthOf(CreateTicketRequestSchema.field.creatorName);
