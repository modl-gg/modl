import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { LoadFailure } from '@/components/ui/LoadFailure';
import {
  useLiveModerationHealth,
  useLiveModerationProjection,
  useLiveWatchList,
  useStopWatchingPlayer,
  type LiveChatModeId,
  type LiveHealthValue,
  type LiveLadderStateId,
  type LiveVoiceModeId,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { toastFailure } from '@/api/failure-toast';
import { describeError } from '@/api/http-error';
import { formatDateWithTime, formatTime } from '@/lib/time/date-utils';
import { SettingsSection } from '../../layout/SettingsSections';

const LADDER_LABELS: Record<LiveLadderStateId, string | null> = {
  normal: null,
  severeOnly: 'settings.live.health.severeOnly',
  reportsOnly: 'settings.live.health.reportsOnly',
  paused: 'settings.live.health.paused',
};

function VoiceHealthLines({ health, percent }: { health: LiveHealthValue; percent: Intl.NumberFormat }) {
  const { t } = useTranslation();
  return (
    <>
      {health.transcriptionPausedUntil !== null && (
        <li className="text-warning">{t('settings.live.health.transcriptionPaused', { time: formatTime(new Date(health.transcriptionPausedUntil)) })}</li>
      )}
      {health.voiceWatchedOnly && <li className="text-warning">{t('settings.live.health.voiceWatchedOnly')}</li>}
      <li>{t('settings.live.health.transcribed', { share: percent.format(health.transcribedShare) })}</li>
      {health.droppedSegmentsLastHour > 0 && (
        <li className="text-warning">{t('settings.live.health.droppedSegments', { count: health.droppedSegmentsLastHour })}</li>
      )}
      {health.disruptiveMicrophonesLastHour > 0 && (
        <li>{t('settings.live.health.microphones', { count: health.disruptiveMicrophonesLastHour })}</li>
      )}
    </>
  );
}

export function LiveHealthLines({ chatMode, voiceMode }: { chatMode: LiveChatModeId; voiceMode: LiveVoiceModeId }) {
  const { t, i18n } = useTranslation();
  const chatActive = chatMode !== 'off';
  const voiceActive = voiceMode !== 'off';
  const active = chatActive || voiceActive;
  const health = useLiveModerationHealth({ enabled: active });
  const projection = useLiveModerationProjection({ enabled: active });
  if (!active || health.data === undefined) return null;
  const percent = new Intl.NumberFormat(i18n.language, { style: 'percent', maximumFractionDigits: 0 });
  const counts = new Intl.NumberFormat(i18n.language);
  const money = new Intl.NumberFormat(i18n.language, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  const ladder = LADDER_LABELS[health.data.ladder];
  const projected = projection.data;
  return (
    <SettingsSection title={t('settings.live.health.title')}>
      <ul className="space-y-1.5 text-sm">
        {ladder !== null && <li className="text-warning">{t(ladder)}</li>}
        {health.data.escalationPausedUntil !== null && (
          <li className="text-warning">{t('settings.live.health.escalationPaused', { time: formatTime(new Date(health.data.escalationPausedUntil)) })}</li>
        )}
        {chatActive && <li>{t('settings.live.health.screened', { share: percent.format(health.data.screenedShare) })}</li>}
        {chatActive && health.data.droppedLinesLastHour > 0 && (
          <li className="text-warning">{t('settings.live.health.dropped', { count: health.data.droppedLinesLastHour })}</li>
        )}
        {voiceActive && <VoiceHealthLines health={health.data} percent={percent} />}
        <li>{t('settings.live.health.tickets', { count: health.data.automodTicketsToday })}</li>
        {projected !== undefined && projected.measuredDays > 0 && (
          <>
            <li>{t('settings.live.health.projection', { escalations: projected.escalationsPerDay, lines: projected.screeningLinesPerDay })}</li>
            <li>
              {t('settings.live.health.tokens', {
                screening: counts.format(projected.screeningTokensPerDay),
                escalation: counts.format(projected.escalationTokensPerDay),
              })}
            </li>
            {voiceActive && <li>{t('settings.live.health.minutes', { count: projected.transcriptionMinutesPerDay })}</li>}
            {projected.costPerDay !== null && (
              <li>{t('settings.live.health.cost', { cost: money.format(projected.costPerDay) })}</li>
            )}
          </>
        )}
      </ul>
    </SettingsSection>
  );
}

export function LiveWatchSection() {
  const { t } = useTranslation();
  const watches = useLiveWatchList();
  const stop = useStopWatchingPlayer();
  if (watches.isLoadingError) {
    return (
      <SettingsSection title={t('settings.live.watch.title')}>
        <LoadFailure
          message={describeError(watches.error, t('common.unknownError'))}
          retrying={watches.isFetching}
          onRetry={() => { void watches.refetch(); }}
        />
      </SettingsSection>
    );
  }
  const entries = watches.data?.entries ?? [];
  if (entries.length === 0) return null;
  const stopWatching = (minecraftUuid: string) => {
    stop.mutate(minecraftUuid, {
      onError: (error) => {
        toastFailure(error, { title: t('settings.live.watch.stopFailed'), description: describeError(error, t('common.unknownError')) });
      },
    });
  };
  return (
    <SettingsSection title={t('settings.live.watch.title')}>
      <ul className="divide-y">
        {entries.map((entry) => (
          <li key={entry.minecraftUuid} className="flex flex-wrap items-center gap-x-5 gap-y-1 py-3 text-sm">
            <span className="min-w-0 flex-1 basis-32 break-all font-medium">{entry.username || entry.minecraftUuid}</span>
            <span className="min-w-0 basis-48 text-muted-foreground">{entry.reason}</span>
            {entry.expiresAt !== null && (
              <span className="text-xs tabular-nums text-muted-foreground">
                {t('settings.live.watch.until', { time: formatDateWithTime(entry.expiresAt) })}
              </span>
            )}
            <Button type="button" variant="ghost" size="sm" disabled={stop.isPending} onClick={() => { stopWatching(entry.minecraftUuid); }}>
              {t('settings.live.watch.stop')}
            </Button>
          </li>
        ))}
      </ul>
    </SettingsSection>
  );
}
