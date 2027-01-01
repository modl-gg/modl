import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import { canViewPlayers } from '@/app/session/permissions';
import { usePlayer } from '@/features/player/players';
import { usePlayerWindow } from '@/features/player/window/PlayerWindowContext';
import { punishmentRecordOf } from '@/features/punishment/punishment-record';
import { useNow } from '@/lib/time/use-now';
import { DetailRow } from './DetailRows';

const MINUTE_MS = 60_000;

function LoadedRecord({ uuid }: { uuid: string }) {
  const { t } = useTranslation();
  const now = useNow(MINUTE_MS);
  const { data: player } = usePlayer(uuid);
  const { openPlayerPunishment } = usePlayerWindow();
  if (player === undefined) return null;

  const { active, past, newestId } = punishmentRecordOf(
    player?.punishments ?? [],
    { all: player?.punishmentCount ?? 0, current: player?.currentPunishmentCount ?? 0 },
    now,
  );
  return (
    <DetailRow label={t('ticket.record.label')}>
      {newestId === undefined ? t('ticket.record.none') : (
        <button
          type="button"
          className="rounded-sm hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          onClick={() => { openPlayerPunishment(uuid, newestId); }}
        >
          {active > 0 && <span className="text-destructive-text">{t('ticket.record.active', { count: active })}</span>}
          {active > 0 && past > 0 && ', '}
          {past > 0 && t('ticket.record.past', { count: past })}
        </button>
      )}
    </DetailRow>
  );
}

export function PlayerRecord({ uuid }: { uuid: string }) {
  const { userPermissions } = usePermissions();
  return uuid !== '' && canViewPlayers(userPermissions) ? <LoadedRecord uuid={uuid} /> : null;
}
