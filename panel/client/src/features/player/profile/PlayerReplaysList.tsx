import { useTranslation } from 'react-i18next';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { StatusBadge, type StatusIntent } from '@/components/ui/StatusBadge';
import { ProfileEmpty } from '@/features/player/profile/ProfileEmpty';
import { Button } from '@/components/ui/Button';
import { usePlayerReplays } from '@/app/use-data';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { formatFileSize } from '@/lib/file-utils';
import { REPLAY_COMPLETE_STATUS } from '@/features/replay/replays';
import { useOpenReplay } from '@/features/replay/use-replay-dialog';

interface PlayerReplaysListProps {
  playerId: string;
}

const REPLAY_STATUS_BADGES: ReadonlyMap<string, { readonly intent: StatusIntent; readonly labelKey: string }> = new Map([
  ['PENDING', { intent: 'warning', labelKey: 'status.pending' }],
  ['FAILED', { intent: 'destructive', labelKey: 'status.error' }],
]);

function ReplayStatusBadge({ status }: { readonly status: string }) {
  const { t } = useTranslation();
  const badge = REPLAY_STATUS_BADGES.get(status);
  if (badge === undefined) return null;
  return <StatusBadge intent={badge.intent}>{t(badge.labelKey)}</StatusBadge>;
}

const PlayerReplaysList = ({ playerId }: PlayerReplaysListProps) => {
  const { t } = useTranslation();
  const { data: replays, isLoading, isLoadingError, refetch } = usePlayerReplays(playerId);
  const openReplay = useOpenReplay();

  if (isLoading) {
    return (
      <div className="flex justify-center py-8">
        <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
      </div>
    );
  }

  if (isLoadingError) {
    return (
      <LoadFailure message={t('player.replaysLoadFailed')} onRetry={() => { void refetch(); }} />
    );
  }

  if (!replays || replays.length === 0) {
    return (
      <ProfileEmpty>{t('player.noReplays')}</ProfileEmpty>
    );
  }

  return (
    <div className="divide-y">
      {replays.map((replay) => (
        <div key={replay.replayId} className="py-3">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2 flex-wrap">
                <span className="font-medium text-sm truncate">
                  {replay.targetName || replay.targetUuid || t('player.unknownPlayer')}
                </span>
                <ReplayStatusBadge status={replay.status} />
              </div>
              <p className="mt-1 text-xs text-muted-foreground">
                {[
                  replay.createdAt ? formatDateWithTime(replay.createdAt) : '',
                  replay.mcVersion,
                  formatFileSize(replay.fileSize),
                  replay.replayId,
                ].filter((part) => part !== '').join(' · ')}
              </p>
            </div>
            <Button
              variant="secondary"
              size="sm"
              onClick={() => { openReplay(replay.replayId); }}
              disabled={replay.status !== REPLAY_COMPLETE_STATUS}
            >
              {t('player.openReplay')}
            </Button>
          </div>
        </div>
      ))}
    </div>
  );
};

export default PlayerReplaysList;
