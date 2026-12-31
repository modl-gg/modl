import { useTranslation } from 'react-i18next';
import { ChevronRight } from 'lucide-react';
import type { PanelTicket } from '@/features/ticket/tickets';
import { formatDate } from '@/lib/time/date-utils';
import { messagePreview, messageSenderName } from '../messages/message-preview';
import { TicketMessageAvatar } from '../messages/TicketMessageAvatar';
import type { TicketMessageView } from '../ticket-view';
import type { TicketConversationState } from './use-ticket-conversation';

interface LastMessageRowProps {
  ticket: PanelTicket;
  conversation: TicketConversationState;
  onOpen: () => void;
}

function LastMessage({ message, ticket, conversation }: { message: TicketMessageView } & Omit<LastMessageRowProps, 'onOpen'>) {
  const { t } = useTranslation();
  return (
    <>
      <TicketMessageAvatar message={message} creatorUuid={ticket.creatorUuid} staff={conversation.staff} />
      <span className="min-w-0 flex-1">
        <span className="flex items-baseline justify-between gap-2">
          <span className="truncate text-sm font-medium">{messageSenderName(message, t)}</span>
          {message.created > 0 && (
            <span className="shrink-0 text-xs text-muted-foreground">{formatDate(new Date(message.created).toISOString())}</span>
          )}
        </span>
        <span className="block truncate text-sm text-muted-foreground">{messagePreview(message)}</span>
      </span>
    </>
  );
}

export function LastMessageRow({ ticket, conversation, onOpen }: LastMessageRowProps) {
  const { t } = useTranslation();
  const message = conversation.messages.at(-1);
  return (
    <button
      type="button"
      data-ticket-conversation
      onClick={onOpen}
      className="flex w-full items-center gap-3 rounded-xl bg-field p-3 text-left hover:bg-field-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
    >
      <span className="sr-only">{t('ticket.tabs.conversation')}</span>
      {message === undefined
        ? <span className="flex-1 text-sm text-muted-foreground">{t('ticket.noMessages')}</span>
        : <LastMessage message={message} ticket={ticket} conversation={conversation} />}
      <ChevronRight className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
    </button>
  );
}
