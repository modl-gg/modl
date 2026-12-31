import { useTranslation } from 'react-i18next';
import { ProfileRecordList } from '@/features/player/profile/ProfileRecordList';
import { keyByContent } from '@/lib/stable-keys';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { focusRequestFor, type PunishmentFocus } from '@/features/player/player-links';
import { recentHistoryOf, type PunishmentHistoryEntry } from '@/features/player/profile/player-profile';
import type { ProfileLoad } from '@/features/player/profile/use-player-profile';
import { useRecentRecords } from '@/features/player/profile/use-recent-records';
import { PunishmentHistoryItem } from './PunishmentHistoryItem';

interface PunishmentHistoryTabProps {
  readonly playerId: string;
  readonly history: readonly PunishmentHistoryEntry[];
  readonly tickets: readonly PlayerTicket[];
  readonly ticketsLoad: ProfileLoad;
  readonly now: number;
  readonly focus: PunishmentFocus | null;
  readonly onOpenPlayer: (uuid: string, username: string) => void;
}

export function PunishmentHistoryTab({ playerId, history, tickets, ticketsLoad, now, focus, onOpenPlayer }: PunishmentHistoryTabProps) {
  const { t } = useTranslation();
  const records = useRecentRecords({
    records: history,
    recent: recentHistoryOf(history, now),
    idOf: (entry) => entry.punishment.id,
    requiredId: focus?.punishmentId,
  });

  return (
    <ProfileRecordList records={records} noneText={t('player.noHistory')} noneRecentText={t('player.noRecentHistory')}>
      {keyByContent(records.shown, (entry) => entry.punishment.id).map(({ key, item: entry }) => (
        <PunishmentHistoryItem
          key={key}
          playerId={playerId}
          entry={entry}
          tickets={tickets}
          ticketsLoad={ticketsLoad}
          now={now}
          focusRequest={focusRequestFor(focus, entry.punishment.id)}
          onOpenPlayer={onOpenPlayer}
        />
      ))}
    </ProfileRecordList>
  );
}
