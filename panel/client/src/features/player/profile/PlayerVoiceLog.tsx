import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { useOpenVoiceClip } from '@/features/voice/use-voice-dialog';
import { usePlayerVoiceLogs, type PlayerVoiceLogEntry } from '@/features/voice/voice-logs';
import { usePermissions } from '@/app/session/use-permissions';
import { canListenToVoice } from '@/app/session/permissions';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { ProfileSection } from './ProfileSection';

function VoiceLogRow({ entry, canListen }: { readonly entry: PlayerVoiceLogEntry; readonly canListen: boolean }) {
  const { t } = useTranslation();
  const openVoiceClip = useOpenVoiceClip();
  const clipId = entry.kind === 'transcript' && canListen ? entry.clipId : null;
  const details = [entry.startedAt === null ? '' : formatDateWithTime(new Date(entry.startedAt)), entry.serverName].filter((part) => part !== '');
  return (
    <li className="flex items-start gap-3 py-2 text-sm" data-player-voice-log={entry.kind}>
      <div className="min-w-0 flex-1 space-y-0.5">
        <p className="wrap-anywhere">{entry.kind === 'transcript' ? entry.text : t('player.voiceLogs.openMicrophone', { count: entry.minutes })}</p>
        <p className="text-xs tabular-nums text-muted-foreground">{details.join(' · ')}</p>
      </div>
      {clipId !== null && (
        <Button type="button" variant="secondary" size="sm" onClick={() => { openVoiceClip(clipId); }}>{t('ticket.voice.listen')}</Button>
      )}
    </li>
  );
}

export function PlayerVoiceLog({ playerId }: { readonly playerId: string }) {
  const { t } = useTranslation();
  const { userPermissions } = usePermissions();
  const logs = usePlayerVoiceLogs(playerId);
  const canListen = canListenToVoice(userPermissions);
  return (
    <ProfileSection title={t('player.voiceLogs.title')} empty={logs.data?.length === 0 ? t('player.voiceLogs.none') : null}>
      {logs.isPending && <LoadingSpinner className="mx-auto my-2 h-5 w-5 text-muted-foreground" />}
      {logs.isLoadingError && <LoadFailure message={t('player.voiceLogs.loadFailed')} onRetry={() => { void logs.refetch(); }} />}
      <ul className="divide-y">
        {logs.data?.map((entry) => <VoiceLogRow key={entry.id} entry={entry} canListen={canListen} />)}
      </ul>
    </ProfileSection>
  );
}
