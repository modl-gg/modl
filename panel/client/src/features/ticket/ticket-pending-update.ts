import type { QueryClient } from '@tanstack/react-query';
import type { PanelTicket, PanelTicketNote, PanelTicketReply, TicketAttachment } from '@/features/ticket/tickets';
import type { TicketAttachmentInput } from './messages/ticket-attachments.ts';
import type { TicketNoteInput, TicketReplyInput, TicketUpdateInput } from './ticket-wire.ts';

export const TICKET_CHANGE_MUTATION_KEY = ['ticket-change'] as const;
export const TICKET_UPDATE_MUTATION_KEY = [...TICKET_CHANGE_MUTATION_KEY, 'update'] as const;

interface TaggedTicket {
  readonly tags: string[];
}

export function changesTicket(variables: unknown, id: string): boolean {
  return typeof variables === 'object' && variables !== null && 'id' in variables && variables.id === id;
}

export function isOnlyPendingTicketChange(queryClient: Pick<QueryClient, 'isMutating'>, id: string): boolean {
  return queryClient.isMutating({
    mutationKey: TICKET_CHANGE_MUTATION_KEY,
    predicate: (mutation) => changesTicket(mutation.state.variables, id),
  }) <= 1;
}

export function withTag<Ticket extends TaggedTicket>(ticket: Ticket, tag: string): Ticket {
  return ticket.tags.includes(tag) ? ticket : { ...ticket, tags: [...ticket.tags, tag] };
}

export function withoutTag<Ticket extends TaggedTicket>(ticket: Ticket, tag: string): Ticket {
  return { ...ticket, tags: ticket.tags.filter((candidate) => candidate !== tag) };
}

function pendingAttachments(attachments: readonly TicketAttachmentInput[] = []): TicketAttachment[] {
  return attachments.map(({ url, fileName, fileType }) => ({ url, fileName, fileType }));
}

export function pendingReply(reply: TicketReplyInput, author: string, created: number): PanelTicketReply {
  return {
    id: reply.id ?? '',
    name: author,
    avatar: '',
    content: reply.content ?? '',
    type: 'staff',
    created,
    staff: true,
    action: reply.action ?? '',
    attachments: pendingAttachments(reply.attachments),
    isPending: true,
  };
}

export function pendingNote(note: TicketNoteInput, author: string, date: number): PanelTicketNote {
  return {
    text: note.text ?? '',
    issuerName: author,
    date,
    attachments: pendingAttachments(note.attachments),
  };
}

export function withOutgoingReplies(messages: PanelTicketReply[], outgoing: readonly PanelTicketReply[]): PanelTicketReply[] {
  const missing = outgoing.filter(({ id }) => !messages.some((message) => message.id === id));
  return missing.length === 0 ? messages : [...messages, ...missing];
}

export function withPendingUpdate(ticket: PanelTicket, update: TicketUpdateInput, author: string, now: number): PanelTicket {
  return {
    ...ticket,
    status: update.status ?? ticket.status,
    locked: update.locked ?? ticket.locked,
    hidden: update.hidden ?? ticket.hidden,
    assignedTo: update.assignees === undefined ? ticket.assignedTo : [...update.assignees],
    notes: update.newNote ? [...ticket.notes, pendingNote(update.newNote, author, now)] : ticket.notes,
  };
}
