import { useTranslation } from 'react-i18next';
import { PunishmentStatusBadge } from '@/features/punishment/PunishmentStatusBadge';
import { OffenseStatusBadge, PunishmentOptionBadges, SeverityBadge } from '@/features/punishment/PunishmentLevelBadges';
import type { PunishmentStatusKind } from '@/features/punishment/punishment-status';
import { formatShortList } from '@/lib/list-format';
import { MUTE_CHANNEL_LABEL_KEYS, muteChannelIds } from '@/features/punishment/voice-scope';
import { displayOffenseStatus, displaySeverity, type PunishmentHistoryEntry } from '@/features/player/profile/player-profile';
import { ProfileRecordTitle } from '@/features/player/profile/ProfileRecord';

interface PunishmentHistoryBadgesProps {
  readonly entry: PunishmentHistoryEntry;
  readonly durationLabel: string | null;
  readonly status: PunishmentStatusKind | null;
}

export function PunishmentHistoryBadges({ entry, durationLabel, status }: PunishmentHistoryBadgesProps) {
  const { t, i18n } = useTranslation();
  const channels = muteChannelIds(entry.punishment.channels).map((channel) => t(MUTE_CHANNEL_LABEL_KEYS[channel]));
  const severity = displaySeverity(entry.punishment);
  const offenseStatus = displayOffenseStatus(entry.punishment);

  return (
    <>
      <ProfileRecordTitle>
        {entry.typeName || t('player.unknownPunishmentType', { ordinal: entry.punishment.typeOrdinal })}
      </ProfileRecordTitle>
      {durationLabel !== null && <span className="text-sm text-muted-foreground">{durationLabel}</span>}
      {channels.length > 0 && <span className="text-sm text-muted-foreground">{formatShortList(channels, i18n.language)}</span>}
      {status !== null && <PunishmentStatusBadge status={status} />}
      <PunishmentOptionBadges options={entry.punishment} />
      {severity !== null && <SeverityBadge severity={severity} />}
      {offenseStatus !== null && <OffenseStatusBadge status={offenseStatus} />}
    </>
  );
}
