import { depthUnder } from '@/lib/navigation/page-depth';
import { isClosedTicketStatus } from '@/features/ticket/ticket-enums';
import { ticketCategoryOfId, type TicketCategory } from '@/features/ticket/ticket-categories';
import type { PanelTicket, PanelTicketReply, TicketAttachment } from '@/features/ticket/tickets';
import { closingActionOf, senderTypeOfReplyType, type TicketSenderType } from './messages/ticket-reply-kind';

export type TicketOpenState = 'Open' | 'Closed';

export interface TicketMessageView {
  id: string;
  sender: string;
  senderType: TicketSenderType;
  content: string;
  created: number;
  staff: boolean;
  avatar: string;
  attachments: TicketAttachment[];
  closedAs: string | undefined;
}

export function ticketCategoryOf(ticket: PanelTicket): TicketCategory {
  return ticketCategoryOfId(ticket.type) ?? 'support';
}

export function ticketOpenStateOf(ticket: PanelTicket): TicketOpenState {
  return ticket.locked || isClosedTicketStatus(ticket.status) ? 'Closed' : 'Open';
}

function senderNameOf(reply: PanelTicketReply, index: number, ticket: PanelTicket): string {
  if (reply.name || reply.staff || index > 0) return reply.name;
  return ticket.creatorName || ticket.reportedBy;
}

export function ticketMessagesOf(ticket: PanelTicket): TicketMessageView[] {
  return ticket.messages.map((reply, index) => ({
    id: reply.id,
    sender: senderNameOf(reply, index, ticket),
    senderType: senderTypeOfReplyType(reply.type),
    content: reply.content,
    created: reply.created,
    staff: reply.staff,
    avatar: reply.avatar,
    attachments: reply.attachments,
    closedAs: closingActionOf(reply.action),
  }));
}

export function isStaffMessage(message: TicketMessageView): boolean {
  return message.senderType === 'staff' || message.staff;
}

export function messageIdentityKey(message: TicketMessageView): string {
  return message.id || `${String(message.created)}|${message.sender}`;
}

export const TICKETS_PAGE_PATH = '/panel/tickets';
export const ticketsDepth = depthUnder(TICKETS_PAGE_PATH);

const URL_SAFE_ID_PREFIX = 'ID-';
const TICKET_ID_PREFIX = '#';

export function ticketIdOfRouteSegment(segment: string): string {
  return segment.startsWith(URL_SAFE_ID_PREFIX) ? segment.replace(URL_SAFE_ID_PREFIX, TICKET_ID_PREFIX) : segment;
}

export function ticketRoutePath(ticketId: string): string {
  return `${TICKETS_PAGE_PATH}/${encodeURIComponent(ticketId.replace(TICKET_ID_PREFIX, URL_SAFE_ID_PREFIX))}`;
}

