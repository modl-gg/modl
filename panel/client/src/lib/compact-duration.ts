import type { TFunction } from 'i18next';

const MILLIS_PER_SECOND = 1000;
const MILLIS_PER_MINUTE = 60 * MILLIS_PER_SECOND;
const MILLIS_PER_HOUR = 60 * MILLIS_PER_MINUTE;
const MILLIS_PER_DAY = 24 * MILLIS_PER_HOUR;

export function formatCompactDuration(durationMs: number, t: TFunction): string {
  const absolute = Math.abs(durationMs);
  const days = Math.floor(absolute / MILLIS_PER_DAY);
  const hours = Math.floor((absolute % MILLIS_PER_DAY) / MILLIS_PER_HOUR);
  const minutes = Math.floor((absolute % MILLIS_PER_HOUR) / MILLIS_PER_MINUTE);
  const seconds = Math.floor((absolute % MILLIS_PER_MINUTE) / MILLIS_PER_SECOND);
  if (days > 0) return hours > 0 ? t('player.compactDuration.daysHours', { days, hours }) : t('player.compactDuration.days', { days });
  if (hours > 0) return minutes > 0 ? t('player.compactDuration.hoursMinutes', { hours, minutes }) : t('player.compactDuration.hours', { hours });
  if (minutes > 0) return seconds > 0 ? t('player.compactDuration.minutesSeconds', { minutes, seconds }) : t('player.compactDuration.minutes', { minutes });
  return t('player.compactDuration.seconds', { seconds });
}

export function formatPunishmentDuration(durationMs: number, t: TFunction): string {
  return durationMs <= 0 ? t('punishment.permanent') : formatCompactDuration(durationMs, t);
}
