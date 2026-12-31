import { useEffect, useId, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ChevronDown, ChevronRight } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { useConfirmAutomatedPunishment } from '@/features/punishment/punishments';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { toast } from '@/components/ui/use-toast';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { formatPunishmentDuration } from '@/lib/time/compact-duration';
import { MANUAL_PUNISHMENTS } from '@/features/punishment/manual-punishments';
import { apiErrorCode, describeError } from '@/api/http-error';
import { allowedModifications, type ModificationType } from '@/features/punishment/punishment-actions';
import { punishmentReason } from '@/features/punishment/punishment-reason';
import { cn } from '@/lib/utils';
import { motionScrollBehavior } from '@/lib/browser/reduced-motion';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { derivePunishmentStatusFromState } from '@/features/punishment/punishment-status';
import { hasPunishmentDetails, isRecordedPunishment, type PunishmentHistoryEntry } from '@/features/player/profile/player-profile';
import type { ProfileLoad } from '@/features/player/profile/use-player-profile';
import { punishmentTimeline } from './punishment-timeline';
import { PunishmentHistoryBadges } from './PunishmentHistoryBadges';
import { PunishmentTimelineLine } from './PunishmentTimelineLine';
import { PunishmentHistoryDetails } from './PunishmentHistoryDetails';
import { PunishmentNoteForm } from './PunishmentNoteForm';
import { PunishmentEvidenceForm } from './PunishmentEvidenceForm';
import { ModifyPunishmentForm } from './ModifyPunishmentForm';
import { PunishmentTicketsForm } from './PunishmentTicketsForm';

type PunishmentActionForm = 'note' | 'evidence' | 'modify' | 'tickets';

const KICK_ORDINAL = MANUAL_PUNISHMENTS.Kick.ordinal;

interface PunishmentHistoryItemProps {
  readonly playerId: string;
  readonly entry: PunishmentHistoryEntry;
  readonly tickets: readonly PlayerTicket[];
  readonly ticketsLoad: ProfileLoad;
  readonly now: number;
  readonly focusRequest: number | null;
  readonly onOpenPlayer: (uuid: string, username: string) => void;
}

const NOT_AWAITING_CONFIRMATION_CODE = 'PUNISHMENT_NOT_AWAITING_CONFIRMATION';

function ActionButton({ label, disabled = false, onClick }: {
  readonly label: string;
  readonly disabled?: boolean;
  readonly onClick: () => void;
}) {
  return (
    <Button variant="secondary" size="sm" className="h-8 text-xs" disabled={disabled} onClick={onClick}>
      {label}
    </Button>
  );
}

function ConfirmAutomatedButton({ playerId, punishmentId }: { readonly playerId: string; readonly punishmentId: string }) {
  const { t } = useTranslation();
  const confirmPunishment = useConfirmAutomatedPunishment();
  const confirm = () => {
    confirmPunishment.mutate({ uuid: playerId, punishmentId }, {
      onSuccess: () => {
        toast({ title: t('toast.success'), description: t('ticket.aiConfirmed') });
      },
      onError: (error) => {
        const description = apiErrorCode(error) === NOT_AWAITING_CONFIRMATION_CODE
          ? t('ticket.ai.errors.notAwaitingConfirmation')
          : describeError(error, t('ticket.aiConfirmFailed'));
        toast({ title: t('toast.error'), description, variant: 'destructive' });
      },
    });
  };
  return <ActionButton label={t('ticket.ai.confirm')} disabled={confirmPunishment.isPending} onClick={confirm} />;
}

function ActionForm({ form, playerId, entry, modifications, tickets, ticketsLoad, now, onClose }: {
  readonly form: PunishmentActionForm;
  readonly modifications: readonly ModificationType[];
  readonly now: number;
  readonly playerId: string;
  readonly entry: PunishmentHistoryEntry;
  readonly tickets: readonly PlayerTicket[];
  readonly ticketsLoad: ProfileLoad;
  readonly onClose: () => void;
}) {
  switch (form) {
    case 'note':
      return <PunishmentNoteForm playerId={playerId} punishmentId={entry.punishment.id} onClose={onClose} />;
    case 'evidence':
      return <PunishmentEvidenceForm playerId={playerId} punishmentId={entry.punishment.id} onClose={onClose} />;
    case 'modify':
      return <ModifyPunishmentForm playerId={playerId} entry={entry} modifications={modifications} now={now} onClose={onClose} />;
    case 'tickets':
      return <PunishmentTicketsForm playerId={playerId} entry={entry} tickets={tickets} ticketsLoad={ticketsLoad} onClose={onClose} />;
  }
}

export function PunishmentHistoryItem({ playerId, entry, tickets, ticketsLoad, now, focusRequest, onOpenPlayer }: PunishmentHistoryItemProps) {
  const { t } = useTranslation();
  const containerRef = useRef<HTMLDivElement>(null);
  const detailsId = useId();
  const isFocused = focusRequest !== null;
  const [isExpanded, setIsExpanded] = useState(isFocused);
  const [shownFocusRequest, setShownFocusRequest] = useState(focusRequest);
  if (focusRequest !== shownFocusRequest) {
    setShownFocusRequest(focusRequest);
    if (focusRequest !== null) setIsExpanded(true);
  }

  useEffect(() => {
    if (focusRequest !== null) containerRef.current?.scrollIntoView({ behavior: motionScrollBehavior(), block: 'center' });
  }, [focusRequest]);

  const [actionForm, setActionForm] = useState<PunishmentActionForm | null>(null);
  const { punishment, effectiveState } = entry;
  const { hasPermission } = usePermissions();
  const modifications = allowedModifications(hasPermission, punishment, entry.punishmentType, now);
  const canAddNote = hasPermission(PERMISSIONS.PUNISHMENT_MODIFY_NOTE);
  const canAddEvidence = hasPermission(PERMISSIONS.PUNISHMENT_MODIFY_EVIDENCE);
  const canManageTickets = hasPermission(PERMISSIONS.PUNISHMENT_MODIFY_TICKETS);
  const canConfirm = punishment.awaitingConfirmation && hasPermission(PERMISSIONS.PUNISHMENT_MODIFY);
  const hasAllowedAction = canAddNote || canAddEvidence || canManageTickets || canConfirm || modifications.length > 0;
  const isRecorded = isRecordedPunishment(entry);
  const canExpand = isRecorded && (hasAllowedAction || hasPunishmentDetails(entry));
  const isKick = punishment.typeOrdinal === KICK_ORDINAL;
  const status = derivePunishmentStatusFromState(punishment, effectiveState);
  const timeline = punishmentTimeline(entry, now);
  const duration = effectiveState.effectiveDuration;
  const reason = punishmentReason(punishment);
  const durationLabel = isRecorded && !isKick && duration !== null && duration !== undefined ? formatPunishmentDuration(duration, t) : null;

  const toggleUnlessSelectingText = () => {
    const isSelectingText = window.getSelection()?.isCollapsed === false;
    if (canExpand && !isSelectingText) setIsExpanded(!isExpanded);
  };

  return (
    <div
      ref={containerRef}
      className={cn(isFocused && 'rounded-md ring-2 ring-primary')}
    >
      <div
        className={cn('rounded-md px-2 py-3', canExpand && 'cursor-pointer hover:bg-muted/50')}
        onClick={toggleUnlessSelectingText}
      >
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0 flex-1">
            <PunishmentHistoryBadges entry={entry} durationLabel={durationLabel} status={isRecorded && !isKick ? status : null} />
          </div>
          {canExpand && (
            <Button
              variant="ghost"
              size="icon"
              className="-my-1 h-7 w-7 shrink-0"
              aria-expanded={isExpanded}
              aria-controls={detailsId}
              aria-label={isExpanded ? t('common.showLess') : t('common.showMore')}
              onClick={(event) => {
                event.stopPropagation();
                setIsExpanded(!isExpanded);
              }}
            >
              {isExpanded ? <ChevronDown className="h-4 w-4" /> : <ChevronRight className="h-4 w-4" />}
            </Button>
          )}
        </div>
        {reason !== null && <p className="mt-1 text-sm">{reason}</p>}
        {timeline !== null && <PunishmentTimelineLine timeline={timeline} />}
        <p className="mt-1 text-xs text-muted-foreground">
          {[
            t('player.byIssuer', { issuer: punishment.issuerName }),
            formatDateWithTime(punishment.issued),
            isRecorded && punishment.id !== '0' ? t('player.punishmentIdLabel', { id: punishment.id }) : '',
          ].filter((part) => part !== '').join(' · ')}
        </p>
      </div>
      {canExpand && isExpanded && (
        <div id={detailsId} className="space-y-3 px-2 pb-4 pt-1">
          <PunishmentHistoryDetails entry={entry} onOpenPlayer={onOpenPlayer} />
          {hasAllowedAction && (
            <div className="flex flex-wrap gap-2">
              {canAddNote && <ActionButton label={t('player.addNote')} onClick={() => setActionForm('note')} />}
              {canAddEvidence && <ActionButton label={t('player.addEvidence')} onClick={() => setActionForm('evidence')} />}
              {modifications.length > 0 && <ActionButton label={t('player.modify')} onClick={() => setActionForm('modify')} />}
              {canManageTickets && <ActionButton label={t('player.tabs.tickets')} onClick={() => setActionForm('tickets')} />}
              {canConfirm && <ConfirmAutomatedButton playerId={playerId} punishmentId={punishment.id} />}
            </div>
          )}
          {actionForm !== null && (
            <ActionForm
              key={actionForm}
              form={actionForm}
              playerId={playerId}
              entry={entry}
              modifications={modifications}
              tickets={tickets}
              ticketsLoad={ticketsLoad}
              now={now}
              onClose={() => setActionForm(null)}
            />
          )}
        </div>
      )}
    </div>
  );
}
