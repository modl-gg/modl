import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { ProfileEmpty } from '@/features/player/profile/ProfileEmpty';
import { keyByContent } from '@/lib/stable-keys';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { focusRequestFor, type PunishmentFocus } from '@/features/player/player-links';
import { recentHistoryOf, type PunishmentHistoryEntry } from '@/features/player/profile/player-profile';
import type { ProfileLoad } from '@/features/player/profile/use-player-profile';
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
  const [isExpanded, setIsExpanded] = useState(false);
  const recentIds = new Set(recentHistoryOf(history, now).map((entry) => entry.punishment.id));
  const [firstShownIds] = useState(recentIds);
  const isShown = (punishmentId: string) => isExpanded || recentIds.has(punishmentId) || firstShownIds.has(punishmentId);
  if (focus !== null && !isShown(focus.punishmentId)) setIsExpanded(true);
  const shown = history.filter((entry) => isShown(entry.punishment.id));

  return (
    <div className="space-y-3">
      <div className="divide-y">
        {keyByContent(shown, (entry) => entry.punishment.id).map(({ key, item: entry }) => (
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
      </div>
      {shown.length === 0 && <ProfileEmpty>{history.length === 0 ? t('player.noHistory') : t('player.noRecentHistory')}</ProfileEmpty>}
      {shown.length < history.length && (
        <div className="flex justify-center">
          <Button variant="secondary" size="sm" onClick={() => { setIsExpanded(true); }}>{t('player.showAllHistory')}</Button>
        </div>
      )}
    </div>
  );
}
