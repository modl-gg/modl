import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import {
  useLiveModerationHealth,
  useLiveModerationProjection,
  useLiveWatchList,
  useStopWatchingPlayer,
  type LiveChatModeId,
  type LiveLadderStateId,
} from '@/hooks/data/live-moderation';
import { SettingsSection } from '../layout/SettingsSections';

const LADDER_LABELS: Record<LiveLadderStateId, string | null> = {
  normal: null,
  severeOnly: 'settings.live.health.severeOnly',
  reportsOnly: 'settings.live.health.reportsOnly',
  paused: 'settings.live.health.paused',
};

export function LiveHealthLines({ chatMode }: { chatMode: LiveChatModeId }) {
  const { t, i18n } = useTranslation();
  const active = chatMode !== 'off';
  const health = useLiveModerationHealth({ enabled: active });
  const projection = useLiveModerationProjection({ enabled: active });
  if (!active || health.data === undefined) return null;
  const percent = new Intl.NumberFormat(i18n.language, { style: 'percent', maximumFractionDigits: 0 });
  const ladder = LADDER_LABELS[health.data.ladder];
  const projected = projection.data;
  return (
    <SettingsSection title={t('settings.live.health.title')}>
      <ul className="space-y-1.5 text-sm">
        {!health.data.chatLoggingAvailable && <li className="text-warning">{t('settings.live.health.chatLoggingOff')}</li>}
        {ladder !== null && <li className="text-warning">{t(ladder)}</li>}
        <li>{t('settings.live.health.screened', { share: percent.format(health.data.screenedShare) })}</li>
        {health.data.droppedLinesLastHour > 0 && (
          <li className="text-warning">{t('settings.live.health.dropped', { count: health.data.droppedLinesLastHour })}</li>
        )}
        <li>{t('settings.live.health.tickets', { count: health.data.automodTicketsToday })}</li>
        {projected !== undefined && projected.measuredDays > 0 && (
          <li>{t('settings.live.health.projection', { escalations: projected.escalationsPerDay, lines: projected.screeningLinesPerDay })}</li>
        )}
      </ul>
    </SettingsSection>
  );
}

export function LiveWatchSection() {
  const { t, i18n } = useTranslation();
  const watches = useLiveWatchList();
  const stop = useStopWatchingPlayer();
  const entries = watches.data ?? [];
  if (entries.length === 0) return null;
  const dates = new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium', timeStyle: 'short' });
  return (
    <SettingsSection title={t('settings.live.watch.title')}>
      <ul className="divide-y">
        {entries.map((entry) => (
          <li key={entry.minecraftUuid} className="flex flex-wrap items-center gap-x-5 gap-y-1 py-3 text-sm">
            <span className="min-w-0 flex-1 basis-32 break-all font-medium">{entry.username || entry.minecraftUuid}</span>
            <span className="min-w-0 basis-48 text-muted-foreground">{entry.reason}</span>
            {entry.expiresAt !== null && (
              <span className="text-xs tabular-nums text-muted-foreground">{t('settings.live.watch.until', { time: dates.format(new Date(entry.expiresAt)) })}</span>
            )}
            <Button type="button" variant="ghost" size="sm" disabled={stop.isPending} onClick={() => { stop.mutate(entry.minecraftUuid); }}>
              {t('settings.live.watch.stop')}
            </Button>
          </li>
        ))}
      </ul>
    </SettingsSection>
  );
}
