import { readSearchParam } from '@/lib/navigation/search-param';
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
  isPending: boolean;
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

export function ticketMessagesOf(ticket: PanelTicket, replies: readonly PanelTicketReply[]): TicketMessageView[] {
  return replies.map((reply, index) => ({
    id: reply.id,
    sender: senderNameOf(reply, index, ticket),
    senderType: senderTypeOfReplyType(reply.type),
    content: reply.content,
    created: reply.created,
    staff: reply.staff,
    avatar: reply.avatar,
    attachments: reply.attachments,
    closedAs: closingActionOf(reply.action),
    isPending: reply.isPending,
  }));
}

export function isStaffMessage(message: TicketMessageView): boolean {
  return message.senderType === 'staff' || message.staff;
}

export function messageIdentityKey(message: TicketMessageView): string {
  return message.id || `${String(message.created)}|${message.sender}`;
}

export function senderTypeLabelKey(message: TicketMessageView): string {
  if (isStaffMessage(message)) return 'playerTicket.staffBadge';
  return message.senderType === 'system' ? 'playerTicket.systemBadge' : 'ticket.playerLabel';
}

const URL_SAFE_ID_PREFIX = 'ID-';
const TICKET_ID_PREFIX = '#';
const TICKETS_ROUTE = '/panel/tickets';

export function ticketIdOfRouteSegment(segment: string): string {
  return segment.startsWith(URL_SAFE_ID_PREFIX) ? segment.replace(URL_SAFE_ID_PREFIX, TICKET_ID_PREFIX) : segment;
}

export function ticketRoutePath(ticketId: string): string {
  return `${TICKETS_ROUTE}/${encodeURIComponent(ticketId.replace(TICKET_ID_PREFIX, URL_SAFE_ID_PREFIX))}`;
}

const VIEW_PARAM = 'view';
const CONVERSATION_VIEW = 'conversation';

export function ticketConversationPath(ticketId: string): string {
  return `${ticketRoutePath(ticketId)}?${VIEW_PARAM}=${CONVERSATION_VIEW}`;
}

export function isConversationSearch(search: string): boolean {
  return readSearchParam(search, VIEW_PARAM) === CONVERSATION_VIEW;
}

export function isConversationAddress(path: string, search: string): boolean {
  return path.startsWith(`${TICKETS_ROUTE}/`) && isConversationSearch(search);
}
