import { useMemo } from 'react';
import { usePermissions } from '@/app/session/use-permissions';
import { PUNISHMENT_APPLY_PREFIX, ticketConversationAccess } from '@/app/session/permissions';
import { useStaff, type StaffMember } from '@/features/settings/staff/members/staff';
import { useOutgoingReplies, type PanelTicket } from '@/features/ticket/tickets';
import { offersPunishment, resolveChoice, type QuickActionEntry, type ResolvedChoice } from '../messages/quick-actions';
import { withOutgoingReplies } from '../ticket-pending-update';
import { ticketCategoryOf, ticketMessagesOf, type TicketMessageView } from '../ticket-view';
import { useQuickActions } from './use-quick-actions';
import { useTicketPunishing, type TicketPunishing } from './use-ticket-punishing';
import { useTicketReopen, type TicketReopen } from './use-ticket-reopen';
import { useTicketReply, type TicketReply } from './use-ticket-reply';

export interface TicketConversationState {
  readonly messages: readonly TicketMessageView[];
  readonly staff: readonly StaffMember[] | undefined;
  readonly reply: TicketReply;
  readonly reopen: TicketReopen;
  readonly punishing: TicketPunishing;
  readonly quickActions: readonly QuickActionEntry[];
  readonly choice: ResolvedChoice;
  readonly canReply: boolean;
  readonly canReopen: boolean;
  readonly showsComposer: boolean;
}

export function useTicketConversation(ticket: PanelTicket): TicketConversationState {
  const { canListStaff, userPermissions } = usePermissions();
  const { data: staffListing } = useStaff({ enabled: canListStaff });
  const category = ticketCategoryOf(ticket);
  const reopen = useTicketReopen(ticket);
  const reply = useTicketReply(ticket);
  const outgoing = useOutgoingReplies(ticket.id);
  const messages = useMemo(
    () => ticketMessagesOf(ticket, withOutgoingReplies(ticket.messages, outgoing)),
    [ticket, outgoing],
  );
  const quickActions = useQuickActions(category);
  const choice = resolveChoice(reply.draft.choice, quickActions);
  const punishing = useTicketPunishing(ticket, reply.draft.choice, choice);
  const { canReply, canReopen } = ticketConversationAccess(userPermissions);
  const mayPunish = userPermissions.some((permission) => permission.startsWith(PUNISHMENT_APPLY_PREFIX));
  const showsComposer = canReply || (mayPunish && offersPunishment(quickActions, category));

  return { messages, staff: staffListing?.staff, reply, reopen, punishing, quickActions, choice, canReply, canReopen, showsComposer };
}
