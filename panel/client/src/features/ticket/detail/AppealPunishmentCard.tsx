import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Section } from '@/components/ui/Section';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { modificationRecordLabel } from '@/features/punishment/punishment-modification-labels';
import { Button } from '@/components/ui/Button';
import { ClickablePlayer } from '@/features/player/ClickablePlayer';
import { EvidenceList, type EvidenceEntry } from '@/features/punishment/evidence/EvidenceList';
import { PunishmentStatusBadge } from '@/features/punishment/PunishmentStatusBadge';
import { OffenseStatusBadge, PunishmentOptionBadges, SeverityBadge } from '@/features/punishment/PunishmentLevelBadges';
import { keyByContent } from '@/lib/stable-keys';
import { usePunishmentById } from '@/features/punishment/punishments';
import { useNow } from '@/lib/time/use-now';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import type { mapPunishment } from '@/features/punishment/punishment-mapping';
import { formatPunishmentDuration } from '@/lib/time/compact-duration';
import { punishmentReason } from '@/features/punishment/punishment-reason';
import { formatDate, formatDateWithRelative } from '@/lib/time/date-utils';
import { derivePunishmentStatus } from '@/features/punishment/punishment-status';
import { PunishmentEvidenceForm } from '@/features/punishment/history/PunishmentEvidenceForm';
import { PunishmentNoteForm } from '@/features/punishment/history/PunishmentNoteForm';
import { ticketRoutePath } from '../ticket-view';
import { DetailRow, DetailRows } from './DetailRows';

type AppealPunishment = ReturnType<typeof mapPunishment>;
type AppealPunishmentNote = AppealPunishment['notes'][number];
type AppealPunishmentModification = AppealPunishment['modifications'][number];

const PLACEHOLDER_BADGE_VALUES: ReadonlySet<string> = new Set(['0', 'null', 'undefined', 'false']);
const STATUS_REFRESH_MS = 30_000;

type OpenForm = 'none' | 'evidence' | 'note';

function badgeValueOf(value: string | undefined): string | undefined {
  const trimmed = value?.trim() ?? '';
  return trimmed === '' || PLACEHOLDER_BADGE_VALUES.has(trimmed) ? undefined : value;
}

function evidenceEntryOf(evidence: AppealPunishment['evidence'][number]): EvidenceEntry {
  return {
    type: evidence.type,
    text: evidence.text,
    url: evidence.url,
    uploadedBy: evidence.uploadedBy,
    uploadedById: evidence.uploadedById,
    uploadedAt: evidence.uploadedAt ?? undefined,
    fileName: evidence.fileName,
    fileType: evidence.fileType,
    fileSize: evidence.fileSize,
  };
}

function issuedByLine(issuer: string | undefined, date: string | null, t: TFunction): string {
  return t('evidence.issuedBy', {
    issuer: issuer || t('evidence.system'),
    date: date ? formatDate(date) : t('common.unknown'),
  });
}

function PunishmentNoteItem({ note }: { note: AppealPunishmentNote }) {
  const { t } = useTranslation();
  return (
    <div className="text-sm">
      <div className="flex items-start">
        <div className="flex-1 min-w-0">
          <span className="break-all">{note.text}</span>
          <p className="text-muted-foreground text-xs mt-1">{issuedByLine(note.issuerName, note.date, t)}</p>
        </div>
      </div>
    </div>
  );
}

function PunishmentModificationItem({ modification }: { modification: AppealPunishmentModification }) {
  const { t } = useTranslation();
  return (
    <div className="text-sm">
      <div className="flex items-start">
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2 mb-1">
            <StatusBadge>{modificationRecordLabel(modification.type, t)}</StatusBadge>
          </div>
          {modification.reason && <div className="mb-1 break-all">{modification.reason}</div>}
          {modification.effectiveDuration !== undefined && (
            <div className="text-muted-foreground text-xs mb-1">
              {t('ticket.appeal.durationLabel', { duration: formatPunishmentDuration(modification.effectiveDuration, t) })}
            </div>
          )}
          <p className="text-muted-foreground text-xs mt-1">{issuedByLine(modification.issuerName, modification.date, t)}</p>
        </div>
      </div>
    </div>
  );
}

function openTicketInNewTab(ticketId: string) {
  window.open(ticketRoutePath(ticketId), '_blank');
}

function PunishmentBadges({ punishment }: { punishment: AppealPunishment }) {
  const severity = badgeValueOf(punishment.severity);
  const offenseStatus = badgeValueOf(punishment.status);

  return (
    <div className="flex flex-wrap gap-2 empty:hidden">
      <PunishmentOptionBadges options={punishment} />
      {severity !== undefined && <SeverityBadge severity={severity} />}
      {offenseStatus !== undefined && <OffenseStatusBadge status={offenseStatus} />}
    </div>
  );
}

function expiryText(punishment: AppealPunishment, t: TFunction): string {
  if (punishment.expires) return formatDateWithRelative(punishment.expires);
  return punishment.active ? t('punishment.permanent') : t('status.inactive');
}

function PunishmentDetails({ punishment, punishmentId }: { punishment: AppealPunishment; punishmentId: string }) {
  const { t } = useTranslation();
  const now = useNow(STATUS_REFRESH_MS);
  const reason = punishmentReason(punishment);
  const [openForm, setOpenForm] = useState<OpenForm>('none');
  const { hasPermission } = usePermissions();
  const canAddEvidence = hasPermission(PERMISSIONS.PUNISHMENT_MODIFY_EVIDENCE);
  const canAddNote = hasPermission(PERMISSIONS.PUNISHMENT_MODIFY_NOTE);
  const playerUuid = punishment.playerUuid ?? '';
  const closeForm = () => {
    setOpenForm('none');
  };

  return (
    <Section
      title={t('ticket.appeal.title')}
      className="space-y-4"
      action={<span className="font-mono text-xs text-muted-foreground">{punishment.id}</span>}
    >
      <DetailRows>
        <DetailRow label={t('evidence.player')}>
          <ClickablePlayer playerText={punishment.playerUsername ?? ''} uuid={punishment.playerUuid} className="text-sm">
            {punishment.playerUsername}
          </ClickablePlayer>
        </DetailRow>
        <DetailRow label={t('ticket.appeal.type')}>{punishment.type}</DetailRow>
        <DetailRow label={t('ticket.appeal.issued')}>{formatDateWithRelative(punishment.issued ?? '')}</DetailRow>
        <DetailRow label={t('punishment.status')}>
          <PunishmentStatusBadge status={derivePunishmentStatus(punishment, now)} />
        </DetailRow>
        {punishment.started && (
          <DetailRow label={t('ticket.appeal.started')}>{formatDateWithRelative(punishment.started)}</DetailRow>
        )}
        <DetailRow label={t('ticket.appeal.expiry')}>{expiryText(punishment, t)}</DetailRow>
        <DetailRow label={t('ticket.appeal.issuedBy')}>{punishment.issuerName}</DetailRow>
      </DetailRows>

      <PunishmentBadges punishment={punishment} />

      {reason !== null && (
        <div>
          <div className="mb-1 text-sm font-medium">{t('ticket.appeal.reason')}</div>
          <div className="text-sm">{reason}</div>
        </div>
      )}

      <div>
        <EvidenceList evidence={punishment.evidence.map(evidenceEntryOf)} />
        {openForm === 'evidence' ? (
          <PunishmentEvidenceForm playerId={playerUuid} punishmentId={punishmentId} onClose={closeForm} />
        ) : canAddEvidence && (
          <Button
            variant="secondary"
            size="sm"
            className="mt-2"
            disabled={playerUuid === ''}
            onClick={() => {
              setOpenForm('evidence');
            }}
          >
            {t('player.addEvidence')}
          </Button>
        )}
      </div>

      <div>
        <div className="flex items-center justify-between mb-1">
          <div className="text-sm font-medium">{t('player.staffNotes')}</div>
          {canAddNote && (
            <Button
              variant="secondary"
              size="sm"
              disabled={playerUuid === '' || openForm === 'note'}
              onClick={() => {
                setOpenForm('note');
              }}
            >
              {t('player.addNote')}
            </Button>
          )}
        </div>
        {punishment.notes.length > 0 ? (
          <div className="space-y-2">
            {keyByContent(punishment.notes, (note) => `${note.id}|${note.date ?? ''}|${note.text}`).map(({ key, item }) => (
              <PunishmentNoteItem key={key} note={item} />
            ))}
          </div>
        ) : (
          <p className="text-xs text-muted-foreground">{t('player.noStaffNotes')}</p>
        )}
        {openForm === 'note' && (
          <PunishmentNoteForm playerId={playerUuid} punishmentId={punishmentId} onClose={closeForm} />
        )}
      </div>

      {punishment.modifications.length > 0 && (
        <div>
          <div className="mb-1 text-sm font-medium">{t('ticket.appeal.modifications')}</div>
          <div className="space-y-2">
            {keyByContent(punishment.modifications, (mod) => `${mod.id}|${mod.type}|${mod.date ?? ''}`).map(({ key, item }) => (
              <PunishmentModificationItem key={key} modification={item} />
            ))}
          </div>
        </div>
      )}

      {punishment.attachedTicketIds.length > 0 && (
        <div>
          <div className="mb-1 text-sm font-medium">{t('ticket.appeal.attachedReports')}</div>
          <div className="flex flex-wrap gap-2">
            {keyByContent(punishment.attachedTicketIds, (ticketId) => ticketId).map(({ key, item: ticketId }) => (
              <Button
                key={key}
                variant="secondary"
                size="sm"
                onClick={() => {
                  openTicketInNewTab(ticketId);
                }}
              >
                {ticketId}
              </Button>
            ))}
          </div>
        </div>
      )}
    </Section>
  );
}

export function AppealPunishmentCard({ punishmentId }: { punishmentId: string }) {
  const { t } = useTranslation();
  const { data: punishment, isLoading, isLoadingError, isFetching, refetch } = usePunishmentById(punishmentId);

  if (isLoading) {
    return (
      <Section title={t('ticket.appeal.title')} className="space-y-2">
        <LoadingSpinner className="h-5 w-5 text-primary" label={t('ticket.appeal.loading')} />
      </Section>
    );
  }

  if (isLoadingError) {
    return (
      <Section title={t('ticket.appeal.title')} className="space-y-2">
        <LoadFailure message={t('ticket.appeal.loadFailed')} retrying={isFetching} onRetry={() => { void refetch(); }} />
      </Section>
    );
  }

  if (!punishment) {
    return null;
  }

  return <PunishmentDetails punishment={punishment} punishmentId={punishmentId} />;
}
