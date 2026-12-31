import { create } from '@bufbuild/protobuf';
import {
  AddNoteRequestSchema,
  AddReplyRequestSchema,
  TicketAssigneesSchema,
  UpdateTicketRequestSchema,
  type AddNoteRequest,
  type AddReplyRequest,
  type UpdateTicketRequest,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { optionalField } from '@/lib/defined-fields.ts';
import { ticketAttachmentStructs, type TicketAttachmentInput } from './messages/ticket-attachments.ts';

export interface TicketReplyInput {
  content?: string;
  attachments?: readonly TicketAttachmentInput[];
  action?: string;
  id?: string;
}

export interface TicketNoteInput {
  text?: string;
  attachments?: readonly TicketAttachmentInput[];
}

export interface TicketUpdateInput {
  status?: string;
  locked?: boolean;
  hidden?: boolean;
  assignees?: readonly string[];
  newReply?: TicketReplyInput;
  newNote?: TicketNoteInput;
}

export function addReplyRequest({ attachments, ...fields }: TicketReplyInput): AddReplyRequest {
  return create(AddReplyRequestSchema, { ...fields, attachments: ticketAttachmentStructs(attachments) });
}

export function addNoteRequest({ attachments, ...fields }: TicketNoteInput): AddNoteRequest {
  return create(AddNoteRequestSchema, { ...fields, attachments: ticketAttachmentStructs(attachments) });
}

export function updateTicketRequest({ newReply, newNote, assignees, ...fields }: TicketUpdateInput): UpdateTicketRequest {
  return create(UpdateTicketRequestSchema, {
    ...fields,
    ...optionalField('assignees', assignees && create(TicketAssigneesSchema, { names: [...assignees] })),
    ...optionalField('newReply', newReply && addReplyRequest(newReply)),
    ...optionalField('newNote', newNote && addNoteRequest(newNote)),
  });
}
