import type { Ref } from 'react';
import { useTranslation } from 'react-i18next';
import type { QuickResponseAction } from '@proto/modl/v1/settings_pb.ts';
import { Button } from '@/components/ui/Button';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import MarkdownHelp from '@/features/markdown/MarkdownHelp';
import { usePermissions } from '@/app/session/use-permissions';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import type { PanelTicket } from '@/features/ticket/tickets';
import { ReplyAttachButton, ReplyText } from './ReplyFields';
import { ReduceDurationFields } from './ReduceDurationFields';
import { appealDecisionNeedsPardon } from '@/features/punishment/punishment-actions';
import {
  appealDecisionOf,
  choiceOfValue,
  choiceValue,
  closesTicket,
  draftWithChoice,
  fillQuickResponseMessage,
  isReduceAction,
  quickActionOf,
  resolveChoice,
  type QuickActionEntry,
  type ResolvedChoice,
} from '../messages/quick-actions';
import { hasReply } from './reply-state';
import type { TicketReply } from './use-ticket-reply';

interface TicketReplyComposerProps {
  ticket: PanelTicket;
  quickActions: readonly QuickActionEntry[];
  choice: ResolvedChoice;
  canReply: boolean;
  reply: TicketReply;
  textRef: Ref<HTMLTextAreaElement>;
}

export function TicketReplyComposer({ ticket, quickActions, choice, canReply, reply, textRef }: TicketReplyComposerProps) {
  const { t } = useTranslation();
  const { hasPermission, canCloseTickets } = usePermissions();
  const { draft, updateDraft, isSubmitting } = reply;

  const needsPardon = (action: QuickResponseAction) => {
    const decision = appealDecisionOf(action);
    return decision !== undefined && appealDecisionNeedsPardon(hasPermission, decision);
  };
  const refusedDecisions = new Set(quickActions.filter(({ action }) => needsPardon(action)).map(({ action }) => appealDecisionOf(action)));
  const quickAction = quickActionOf(choice);
  const isTooLong = draft.text.length > MESSAGE_MAX_LENGTH;
  const canSend = canReply && (quickAction === undefined || !needsPardon(quickAction)) && hasReply(draft) && !isTooLong;
  const placeholder = quickAction?.message
    ? fillQuickResponseMessage(quickAction.message, ticket.reportedPlayer)
    : t('ticket.replyLabel');

  const settlesTicket = closesTicket(choice) || appealDecisionOf(quickAction) !== undefined;

  const choose = (value: string) => {
    const chosen = choiceOfValue(value);
    const chosenAction = quickActionOf(resolveChoice(chosen, quickActions));
    const template = canReply && chosenAction !== undefined ? fillQuickResponseMessage(chosenAction.message, ticket.reportedPlayer) : '';
    updateDraft((previous) => draftWithChoice(previous, chosen, template.slice(0, MESSAGE_MAX_LENGTH)));
  };

  const submit = () => {
    if (canSend) reply.submit(choice);
  };

  const close = () => {
    reply.submit({ kind: 'close' }, t('ticket.closeMessage'));
  };

  return (
    <>
      {refusedDecisions.has('pardon') && (
        <p className="mb-3 text-xs text-muted-foreground">{t('ticket.appeal.approvalNeedsPardon')}</p>
      )}
      {refusedDecisions.has('reduce') && (
        <p className="mb-3 text-xs text-muted-foreground">{t('ticket.appeal.reductionNeedsPardon')}</p>
      )}

      {isReduceAction(quickAction) && (
        <ReduceDurationFields
          duration={draft.reduceDuration}
          onChange={(reduceDuration) => {
            updateDraft((previous) => ({ ...previous, reduceDuration }));
          }}
        />
      )}

      <div className="space-y-3">
        <ReplyText textRef={textRef} reply={reply} placeholder={placeholder} disabled={!canReply} onSend={submit} />
        {isTooLong && <p className="text-sm text-destructive-text">{t('publicReply.characterCount', { used: draft.text.length, max: MESSAGE_MAX_LENGTH })}</p>}

        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            {quickActions.length > 0 && (
              <Select value={choiceValue(choice.kind === 'quick' ? draft.choice : { kind: 'comment' })} onValueChange={choose}>
                <SelectTrigger aria-label={t('ticket.quickReply')} className="h-8 w-auto max-w-full gap-2 text-sm">
                  <SelectValue>{quickAction?.name ?? t('ticket.quickReply')}</SelectValue>
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={choiceValue({ kind: 'comment' })}>{t('ticket.noQuickReply')}</SelectItem>
                  {quickActions.map(({ key, action }) => (
                    <SelectItem key={key} value={choiceValue({ kind: 'quick', key })} disabled={needsPardon(action)}>{action.name}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
            <ReplyAttachButton ticketId={ticket.id} reply={reply} disabled={!canReply} />
            <span className="max-sm:hidden"><MarkdownHelp /></span>
          </div>
          <div className="ml-auto flex items-center gap-2">
            {canCloseTickets && canReply && !settlesTicket && (
              <Button variant="secondary" size="sm" onClick={close} disabled={isSubmitting || isTooLong}>{t('ticket.close')}</Button>
            )}
            <Button size="sm" onClick={submit} disabled={!canSend || isSubmitting}>
              {t(closesTicket(choice) ? 'ticket.sendAndClose' : 'ticket.send')}
            </Button>
          </div>
        </div>
      </div>
    </>
  );
}
