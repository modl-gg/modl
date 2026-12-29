import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import type { QuickResponseAction } from '@proto/modl/v1/settings_pb.ts';
import { Chip, ChipRemoveButton } from '@/components/ui/Chip';
import { Button } from '@/components/ui/Button';
import { Textarea } from '@/components/ui/Textarea';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import MarkdownHelp from '@/features/markdown/MarkdownHelp';
import { keyByContent } from '@/lib/stable-keys';
import MediaUpload from '@/features/media/MediaUpload';
import { usePermissions } from '@/app/session/use-permissions';
import type { PanelTicket } from '@/features/ticket/tickets';
import { PendingFilePreview } from './PendingFilePreview';
import { ReduceDurationFields } from './ReduceDurationFields';
import { TicketPunishmentPanel } from './TicketPunishmentPanel';
import { truncateFileName } from '../messages/file-names';
import { appealDecisionNeedsPardon } from '@/features/punishment/punishment-actions';
import {
  appealDecisionOf,
  choiceOfValue,
  choiceValue,
  draftWithChoice,
  fillQuickResponseMessage,
  isReduceAction,
  quickActionOf,
  resolveChoice,
  type QuickActionEntry,
  type ResolvedChoice,
} from '../messages/quick-actions';
import { isReportCategory, type TicketCategory } from '@/features/ticket/ticket-categories';
import type { TicketReply } from './use-ticket-reply';

function pendingFileKey(file: File): string {
  return `${file.name}|${String(file.size)}|${String(file.lastModified)}`;
}

interface TicketReplyComposerProps {
  ticket: PanelTicket;
  category: TicketCategory;
  quickActions: readonly QuickActionEntry[];
  canReply: boolean;
  reply: TicketReply;
}

export function TicketReplyComposer({ ticket, category, quickActions, canReply, reply }: TicketReplyComposerProps) {
  const { t } = useTranslation();
  const { hasPermission, canCloseTickets } = usePermissions();
  const { draft, updateDraft, isSubmitting } = reply;
  const pendingFiles = draft.files;

  const needsPardon = (action: QuickResponseAction) => {
    const decision = appealDecisionOf(action);
    return decision !== undefined && appealDecisionNeedsPardon(hasPermission, decision);
  };
  const refusedDecisions = new Set(quickActions.filter(({ action }) => needsPardon(action)).map(({ action }) => appealDecisionOf(action)));
  const choice = resolveChoice(draft.choice, quickActions);
  const quickAction = quickActionOf(choice);
  const showPunishment = isReportCategory(category) && quickAction?.showPunishment === true;
  const canSend = canReply && (quickAction === undefined || !needsPardon(quickAction)) && draft.text.trim() !== '';
  const placeholder = quickAction?.message
    ? fillQuickResponseMessage(quickAction.message, ticket.reportedPlayer)
    : t('ticket.replyLabel');

  const templateOf = (chosen: ResolvedChoice): string => {
    switch (chosen.kind) {
      case 'comment':
        return '';
      case 'close':
        return t('ticket.closeMessage');
      case 'quick':
        return fillQuickResponseMessage(chosen.action.message, ticket.reportedPlayer);
    }
  };

  const choose = (value: string) => {
    const chosen = choiceOfValue(value);
    const template = canReply ? templateOf(resolveChoice(chosen, quickActions)) : '';
    updateDraft((previous) => draftWithChoice(previous, chosen, template));
  };

  const submit = () => {
    if (canSend) reply.submit(choice);
  };

  return (
    <div className="border rounded-md p-3">
      <div className="mb-3 space-y-2">
        <div className="flex flex-wrap items-center gap-2">
          <Label htmlFor="ticket-reply-action">{t('ticket.replyAction')}</Label>
          <Select value={choiceValue(choice.kind === 'quick' ? draft.choice : choice)} onValueChange={choose}>
            <SelectTrigger id="ticket-reply-action" className="h-9 w-auto min-w-48 max-w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={choiceValue({ kind: 'comment' })}>{t('ticket.actions.comment')}</SelectItem>
              {quickActions.map(({ key, action }) => (
                <SelectItem key={key} value={choiceValue({ kind: 'quick', key })} disabled={needsPardon(action)}>{action.name}</SelectItem>
              ))}
              {canCloseTickets && <SelectItem value={choiceValue({ kind: 'close' })}>{t('common.close')}</SelectItem>}
            </SelectContent>
          </Select>
        </div>
        {refusedDecisions.has('pardon') && (
          <p className="text-xs text-muted-foreground">{t('ticket.appeal.approvalNeedsPardon')}</p>
        )}
        {refusedDecisions.has('reduce') && (
          <p className="text-xs text-muted-foreground">{t('ticket.appeal.reductionNeedsPardon')}</p>
        )}
      </div>

      {isReduceAction(quickAction) && (
        <ReduceDurationFields
          duration={draft.reduceDuration}
          onChange={(reduceDuration) => {
            updateDraft((previous) => ({ ...previous, reduceDuration }));
          }}
        />
      )}

      {showPunishment && (
        <TicketPunishmentPanel
          key={reply.sentCount}
          ticketId={ticket.id}
          playerUuid={ticket.reportedPlayerUuid}
          playerName={ticket.reportedPlayer}
          sendWithPunishment={async (apply) => reply.sendWithPunishment(choice, apply)}
        />
      )}

      <div className="space-y-3">
        <Textarea
          className="min-h-[120px] resize-none"
          aria-label={t('ticket.replyLabel')}
          placeholder={placeholder}
          disabled={!canReply}
          value={draft.text}
          onChange={(event) => {
            const text = event.target.value;
            updateDraft((previous) => ({ ...previous, text }));
          }}
        />

        {pendingFiles.length > 0 && (
          <div className="flex flex-wrap gap-2">
            {keyByContent(pendingFiles, pendingFileKey).map(({ key, item: file }) => (
              <Chip key={key}>
                <PendingFilePreview file={file} />
                <span>{truncateFileName(file.name)}</span>
                <span className="text-[10px]">{t('ticket.pendingFile')}</span>
                <ChipRemoveButton
                  label={t('ticket.removeFile', { name: file.name })}
                  onClick={() => {
                    updateDraft((previous) => ({ ...previous, files: previous.files.filter((candidate) => candidate !== file) }));
                  }}
                />
              </Chip>
            ))}
          </div>
        )}

        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <MediaUpload
              uploadType="ticket"
              attachedCount={pendingFiles.length}
              autoUpload={false}
              disabled={!canReply}
              onFilesSelected={(files) => {
                updateDraft((previous) => ({ ...previous, files: [...previous.files, ...files] }));
              }}
              metadata={{ ticketId: ticket.id, fieldId: 'reply' }}
              variant="button-only"
              maxFiles={5}
            />
            <MarkdownHelp />
          </div>
          <Button size="sm" onClick={submit} disabled={!canSend || isSubmitting}>
            {isSubmitting && <Loader2 className="h-4 w-4 mr-1.5 animate-spin" />}
            {t('ticket.send')}
          </Button>
        </div>
      </div>
    </div>
  );
}
