import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { Button } from '@/components/ui/Button';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { EvidenceList } from '@/features/punishment/evidence/EvidenceList';
import { keyByContent } from '@/lib/stable-keys';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { formatPunishmentDuration } from '@/lib/time/compact-duration';
import { refusalText } from '@/api/refusal-messages';
import { modificationRecordLabel } from '@/features/punishment/punishment-modification-labels';
import { ticketRoutePath } from '@/features/ticket/ticket-view';
import { useOpenVoiceClip } from '@/features/voice/use-voice-dialog';
import { formatClipTime } from '@/features/voice/audio/voice-lanes';
import { useTicketsMedia } from '@/features/ticket/tickets';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { isRecordedPunishment, toEvidenceEntry, type PunishmentHistoryEntry, type PunishmentModificationRecord } from '@/features/player/profile/player-profile';
import { LinkedBansList } from './LinkedBansList';

function StaffNotes({ entry }: { readonly entry: PunishmentHistoryEntry }) {
  const { t } = useTranslation();
  const { notes } = entry.punishment;
  if (notes.length === 0) return null;
  return (
    <div>
      <p className="text-xs font-medium text-muted-foreground mb-1">{t('player.staffNotes')}</p>
      <ul className="space-y-2">
        {keyByContent(notes, (note) => note.id || note.text).map(({ key, item: note }) => (
          <li key={key} className="text-sm">
            <p>{note.text}</p>
            <p className="text-muted-foreground text-xs">
              {t('evidence.issuedBy', {
                issuer: note.issuerName ?? t('common.unknown'),
                date: note.date === null ? t('common.unknown') : formatDateWithTime(note.date),
              })}
            </p>
          </li>
        ))}
      </ul>
    </div>
  );
}

function AttachedTickets({ ticketIds }: { readonly ticketIds: readonly string[] }) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  if (ticketIds.length === 0) return null;
  return (
    <div>
      <p className="text-xs font-medium text-muted-foreground mb-1">{t('player.attachedTickets')}</p>
      <div className="flex flex-wrap gap-1">
        {keyByContent(ticketIds, (ticketId) => ticketId).map(({ key, item: ticketId }) => (
          <Button key={key} variant="secondary" size="sm" className="h-7 px-2 text-xs" onClick={() => navigate(ticketRoutePath(ticketId))}>
            {ticketId}
          </Button>
        ))}
      </div>
    </div>
  );
}

function AttachedVoiceClips({ ticketIds }: { readonly ticketIds: readonly string[] }) {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const openVoiceClip = useOpenVoiceClip();
  const allowed = hasPermission(PERMISSIONS.VOICE_LISTEN) && hasPermission(PERMISSIONS.TICKET_VIEW_ALL);
  const media = useTicketsMedia(ticketIds, { enabled: allowed });
  const clips = [...new Map((media.data ?? [])
    .filter((entry) => entry.kind === 'voice' && entry.status === 'complete')
    .map((entry) => [entry.id, entry] as const)).values()];
  if (!allowed || (clips.length === 0 && !media.isLoadingError)) return null;
  return (
    <div data-punishment-voice>
      <p className="text-xs font-medium text-muted-foreground mb-1">{t('player.voiceClips')}</p>
      {media.isLoadingError && (
        <LoadFailure
          className="py-2"
          message={refusalText(media.error, t, t('common.unknownError'))}
          retrying={media.isFetching}
          onRetry={() => { void media.refetch(); }}
        />
      )}
      <ul className="space-y-1">
        {clips.map((clip) => (
          <li key={clip.id} className="flex items-center gap-3 text-sm">
            <span className="min-w-0 flex-1 truncate">{formatDateWithTime(clip.capturedAt)}</span>
            <span className="font-mono text-xs tabular-nums text-muted-foreground">{formatClipTime(clip.durationMs)}</span>
            <Button variant="secondary" size="sm" className="h-7 px-2 text-xs" onClick={() => { openVoiceClip(clip.id); }}>
              {t('ticket.voice.listen')}
            </Button>
          </li>
        ))}
      </ul>
    </div>
  );
}

function ModificationItem({ modification }: { readonly modification: PunishmentModificationRecord }) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const appealTicketId = modification.appealTicketId ?? '';
  return (
    <div className="border-l-2 pl-3 text-xs">
      <div className="flex justify-between items-start gap-2">
        <span className="text-sm font-medium">{modificationRecordLabel(modification.type, t)}</span>
        <span className="text-muted-foreground">{formatDateWithTime(modification.date)}</span>
      </div>
      {modification.reason !== '' && <p className="text-sm">{modification.reason}</p>}
      {modification.effectiveDuration !== undefined && (
        <p className="text-muted-foreground">
          {t('player.newDurationValue', { duration: formatPunishmentDuration(modification.effectiveDuration, t) })}
        </p>
      )}
      <div className="flex items-center justify-between">
        <p className="text-muted-foreground text-xs">{t('player.byIssuer', { issuer: modification.issuerName ?? t('common.unknown') })}</p>
        {appealTicketId !== '' && (
          <Button variant="secondary" size="sm" className="h-7 px-2 text-xs" onClick={() => navigate(ticketRoutePath(appealTicketId))}>
            {t('player.viewAppeal')}
          </Button>
        )}
      </div>
    </div>
  );
}

interface PunishmentHistoryDetailsProps {
  readonly entry: PunishmentHistoryEntry;
  readonly onOpenPlayer: (uuid: string, username: string) => void;
}

export function PunishmentHistoryDetails({ entry, onOpenPlayer }: PunishmentHistoryDetailsProps) {
  const { t } = useTranslation();
  const { punishment, effectiveState } = entry;
  return (
    <>
      <EvidenceList evidence={punishment.evidence.map(toEvidenceEntry)} />
      <StaffNotes entry={entry} />
      <AttachedTickets ticketIds={punishment.attachedTicketIds} />
      <AttachedVoiceClips ticketIds={punishment.attachedTicketIds} />
      {punishment.altBlocking === true && isRecordedPunishment(entry) && (
        <LinkedBansList punishmentId={punishment.id} onOpenPlayer={onOpenPlayer} />
      )}
      {effectiveState.hasModifications && (
        <div>
          <p className="text-xs font-medium text-muted-foreground mb-1">{t('player.modificationHistory')}</p>
          <div className="space-y-2">
            {keyByContent(effectiveState.modifications, (modification) => modification.id || modification.type).map(({ key, item: modification }) => (
              <ModificationItem key={key} modification={modification} />
            ))}
          </div>
        </div>
      )}
    </>
  );
}
