export type RelativeTimeTier =
  | { readonly kind: 'justNow' }
  | { readonly kind: 'relative'; readonly value: number; readonly unit: Intl.RelativeTimeFormatUnit };

const MILLIS_PER_MINUTE = 60 * 1000;
const MINUTES_PER_HOUR = 60;
const HOURS_PER_DAY = 24;
const DAYS_PER_WEEK = 7;
const DAYS_PER_MONTH = 30;
const DAYS_PER_YEAR = 365;

const relative = (value: number, unit: Intl.RelativeTimeFormatUnit): RelativeTimeTier => ({ kind: 'relative', value, unit });

export function relativeTimeTier(elapsedMs: number): RelativeTimeTier {
  const minutes = Math.floor(elapsedMs / MILLIS_PER_MINUTE);
  if (minutes < 1) return { kind: 'justNow' };
  if (minutes < MINUTES_PER_HOUR) return relative(minutes, 'minute');
  const hours = Math.floor(minutes / MINUTES_PER_HOUR);
  if (hours < HOURS_PER_DAY) return relative(hours, 'hour');
  const days = Math.floor(hours / HOURS_PER_DAY);
  if (days < DAYS_PER_WEEK) return relative(days, 'day');
  if (days < DAYS_PER_MONTH) return relative(Math.floor(days / DAYS_PER_WEEK), 'week');
  if (days < DAYS_PER_YEAR) return relative(Math.floor(days / DAYS_PER_MONTH), 'month');
  return relative(Math.floor(days / DAYS_PER_YEAR), 'year');
}

export function signedRelativeTimeTier(deltaMs: number): RelativeTimeTier {
  const tier = relativeTimeTier(Math.abs(deltaMs));
  return tier.kind === 'relative' && deltaMs < 0 ? relative(-tier.value, tier.unit) : tier;
}
