import { useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ArrowDown } from 'lucide-react';
import { useAuth } from '@/app/session/use-auth';
import { Button } from '@/components/ui/Button';
import { StepSlide } from '@/components/ui/Slide';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import type { PanelTicket } from '@/features/ticket/tickets';
import { keyByContent } from '@/lib/stable-keys';
import { linkedMessageId, withQuote } from '../messages/message-actions';
import { groupMessages } from '../messages/message-groups';
import { draftWithChoice } from '../messages/quick-actions';
import { messageIdentityKey } from '../ticket-view';
import { ComposerBar } from './ComposerBar';
import { sameStaffName } from './staff-name-key';
import { TicketMessageGroup } from './TicketMessageGroup';
import { TicketPunishView } from './TicketPunishView';
import { TicketReopenForm } from './TicketReopenForm';
import { TicketReplyComposer } from './TicketReplyComposer';
import { useConversationScroll } from './use-conversation-scroll';
import type { TicketConversationState } from './use-ticket-conversation';

function NewMessagesButton({ onClick }: { onClick: () => void }) {
  const { t } = useTranslation();
  return (
    <Button size="sm" className="gap-1.5" onClick={onClick}>
      {t('ticket.newMessages')}
      <ArrowDown className="h-4 w-4" aria-hidden="true" />
    </Button>
  );
}

export function TicketConversation({ ticket, conversation }: { ticket: PanelTicket; conversation: TicketConversationState }) {
  const { t } = useTranslation();
  const { user } = useAuth();
  const { messages, staff, reply, reopen, punishing, quickActions, choice, canReply, canReopen, showsComposer } = conversation;

  const newestSender = messages.at(-1)?.sender ?? '';
  const newestIsOwn = newestSender !== '' && sameStaffName(newestSender, user?.username ?? '');
  const { listRef, notePosition, hasNewMessages, showNewest } = useConversationScroll(messages.length, newestIsOwn);
  const replyTextRef = useRef<HTMLTextAreaElement>(null);
  const [linkedId] = useState(() => linkedMessageId(window.location.hash));

  const quote = (text: string) => {
    reply.updateDraft((previous) => ({ ...previous, text: withQuote(previous.text, text, MESSAGE_MAX_LENGTH) }));
    const field = replyTextRef.current;
    if (field === null) return;
    field.focus();
    window.requestAnimationFrame(() => {
      field.setSelectionRange(field.value.length, field.value.length);
      field.scrollTop = field.scrollHeight;
    });
  };

  const leavePunishing = () => {
    reply.updateDraft((previous) => draftWithChoice(previous, { kind: 'comment' }, ''));
  };

  return (
    <StepSlide step={punishing.isOpen ? 1 : 0} className="flex min-h-0 flex-1 flex-col">
      {punishing.isOpen ? (
        <TicketPunishView ticket={ticket} choice={choice} punishing={punishing} reply={reply} canReply={canReply} onBack={leavePunishing} />
      ) : (
        <section aria-label={t('ticket.tabs.conversation')} className="flex min-h-0 flex-1 flex-col">
          <div
            ref={listRef}
            data-ticket-messages
            onScroll={notePosition}
            className="flex min-h-0 flex-1 flex-col-reverse overflow-y-auto overscroll-contain px-3 pt-3 pb-3 lg:rounded-t-xl lg:px-5 lg:pt-5"
          >
            {messages.length === 0 && <p className="m-auto py-4 text-center text-sm text-muted-foreground">{t('ticket.noMessages')}</p>}
            <div className="space-y-6">
              {keyByContent(groupMessages(messages), ({ first }) => messageIdentityKey(first)).map(({ key, item }) => (
                <TicketMessageGroup
                  key={key}
                  group={item}
                  creatorUuid={ticket.creatorUuid}
                  staff={staff}
                  ticketId={ticket.id}
                  linkedId={linkedId}
                  onQuote={!ticket.locked && canReply ? quote : undefined}
                />
              ))}
            </div>
          </div>

          {hasNewMessages && (
            <div className="relative">
              <div className="absolute bottom-2 left-1/2 -translate-x-1/2"><NewMessagesButton onClick={showNewest} /></div>
            </div>
          )}

          {(ticket.locked || showsComposer) && (
            <ComposerBar>
              {ticket.locked
                ? <TicketReopenForm reopen={reopen} canReopen={canReopen} />
                : <TicketReplyComposer ticket={ticket} quickActions={quickActions} choice={choice} canReply={canReply} reply={reply} textRef={replyTextRef} />}
            </ComposerBar>
          )}
        </section>
      )}
    </StepSlide>
  );
}
