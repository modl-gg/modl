import i18n from '@/lib/i18n';
import { calendarDayDate } from '@/lib/calendar-day';
import { relativeTimeTier } from './relative-time';

export const PRETTY_DATE_FORMAT = 'MMM D, YYYY';
export const DEFAULT_DATE_FORMAT = PRETTY_DATE_FORMAT;

let _dateFormat = DEFAULT_DATE_FORMAT;
let _dateLocale = 'en';

export const setDateFormat = (fmt: string) => {
  _dateFormat = fmt;
};

export const setDateLocale = (lang: string) => {
  _dateLocale = lang || 'en';
};

type PrettyVariant = 'date' | 'time';

const prettyFormatterCache = new Map<string, Intl.DateTimeFormat>();

const prettyFormatterOptions = (variant: PrettyVariant): Intl.DateTimeFormatOptions => {
  if (variant === 'date') {
    return { month: 'short', day: 'numeric', year: 'numeric' };
  }
  const timeOptions: Intl.DateTimeFormatOptions = { hour: 'numeric', minute: '2-digit' };
  return _dateLocale.startsWith('en') ? { ...timeOptions, hour12: true } : timeOptions;
};

const getPrettyFormatter = (variant: PrettyVariant): Intl.DateTimeFormat => {
  const key = `${_dateLocale}:${variant}`;
  const cached = prettyFormatterCache.get(key);
  if (cached) {
    return cached;
  }
  let formatter: Intl.DateTimeFormat;
  try {
    formatter = new Intl.DateTimeFormat(_dateLocale, prettyFormatterOptions(variant));
  } catch {
    formatter = new Intl.DateTimeFormat('en', prettyFormatterOptions(variant));
  }
  prettyFormatterCache.set(key, formatter);
  return formatter;
};

export const formatPrettyDate = (date: Date): string => getPrettyFormatter('date').format(date);

const relativeFormatterCache = new Map<string, Intl.RelativeTimeFormat>();

const getRelativeFormatter = (): Intl.RelativeTimeFormat => {
  const cached = relativeFormatterCache.get(_dateLocale);
  if (cached) {
    return cached;
  }
  let formatter: Intl.RelativeTimeFormat;
  try {
    formatter = new Intl.RelativeTimeFormat(_dateLocale, { numeric: 'always', style: 'short' });
  } catch {
    formatter = new Intl.RelativeTimeFormat('en', { numeric: 'always', style: 'short' });
  }
  relativeFormatterCache.set(_dateLocale, formatter);
  return formatter;
};

const formatRelative = (value: number, unit: Intl.RelativeTimeFormatUnit): string => getRelativeFormatter().format(value, unit);

const unknownDateText = (): string => i18n.t('common.unknown');

const invalidDateText = (): string => i18n.t('common.invalidDate');

const formatPrettyTime = (date: Date): string => getPrettyFormatter('time')
  .formatToParts(date)
  .map((part) => (part.type === 'dayPeriod' ? part.value.toLowerCase() : part.value))
  .join('');

export const formatPrettyDateTime = (date: Date): string => `${formatPrettyDate(date)} - ${formatPrettyTime(date)}`;

const pad = (n: number): string => n.toString().padStart(2, '0');

const formatClockTime = (date: Date): string => `${pad(date.getHours())}:${pad(date.getMinutes())}`;

const formatDateParts = (date: Date, includeTime: boolean): string => {
  if (_dateFormat === PRETTY_DATE_FORMAT) {
    return includeTime ? formatPrettyDateTime(date) : formatPrettyDate(date);
  }

  const mm = pad(date.getMonth() + 1);
  const dd = pad(date.getDate());
  const yyyy = date.getFullYear().toString();

  let datePart: string;
  switch (_dateFormat) {
    case 'DD/MM/YYYY':
      datePart = `${dd}/${mm}/${yyyy}`;
      break;
    case 'YYYY-MM-DD':
      datePart = `${yyyy}-${mm}-${dd}`;
      break;
    default:
      datePart = `${mm}/${dd}/${yyyy}`;
      break;
  }

  if (!includeTime) return datePart;

  return `${datePart} ${formatClockTime(date)}`;
};

export const formatTime = (date: Date | number): string => {
  const dateObj = typeof date === 'number' ? new Date(date) : date;
  if (isNaN(dateObj.getTime())) {
    return invalidDateText();
  }
  return _dateFormat === PRETTY_DATE_FORMAT ? formatPrettyTime(dateObj) : formatClockTime(dateObj);
};

export const formatChartDateLabel = (label: string | number): string => {
  const text = String(label);
  const date = calendarDayDate(text);
  return date === null ? text : formatDateParts(date, false);
};

export const formatCalendarDay = (day: string): string => {
  const date = calendarDayDate(day);
  return date === null ? invalidDateText() : formatDateParts(date, false);
};

export const formatDate = (dateString: string): string => {
  try {
    if (!dateString || dateString === 'Invalid Date') {
      return unknownDateText();
    }

    const date = new Date(dateString);

    if (isNaN(date.getTime())) {
      return invalidDateText();
    }

    return formatDateParts(date, true);
  } catch {
    return invalidDateText();
  }
};

export const formatDateOnly = (date: Date | string): string => {
  try {
    const dateObj = typeof date === 'string' ? new Date(date) : date;
    if (isNaN(dateObj.getTime())) {
      return invalidDateText();
    }
    return formatDateParts(dateObj, false);
  } catch {
    return invalidDateText();
  }
};

export const formatDateWithTime = (date: Date | string | null | undefined): string => {
  if (date === null || date === undefined || date === '') return unknownDateText();

  const dateObj = typeof date === 'string' ? new Date(date) : date;

  if (isNaN(dateObj.getTime())) {
    return invalidDateText();
  }

  return formatDateParts(dateObj, true);
};

export const formatTimeAgo = (dateString: string | Date): string => {
  try {
    const date = new Date(dateString);

    if (isNaN(date.getTime())) {
      return unknownDateText();
    }

    const tier = relativeTimeTier(Date.now() - date.getTime());
    return tier.kind === 'justNow' ? i18n.t('common.justNow') : formatRelative(-tier.value, tier.unit);
  } catch {
    return unknownDateText();
  }
};

export const formatDateWithRelative = (dateString: string): string => {
  try {
    if (!dateString) return unknownDateText();

    const date = new Date(dateString);

    if (isNaN(date.getTime())) {
      return invalidDateText();
    }

    const now = new Date();
    const timeDiff = date.getTime() - now.getTime();

    const formattedDate = formatDateParts(date, true);

    const absDiff = Math.abs(timeDiff);
    const minutes = Math.floor(absDiff / (1000 * 60));
    const hours = Math.floor(minutes / 60);
    const days = Math.floor(hours / 24);

    const direction = timeDiff > 0 ? 1 : -1;
    let relativeText: string;
    if (days > 0) {
      relativeText = formatRelative(direction * days, 'day');
    } else if (hours > 0) {
      relativeText = formatRelative(direction * hours, 'hour');
    } else if (minutes > 0) {
      relativeText = formatRelative(direction * minutes, 'minute');
    } else {
      relativeText = i18n.t('common.justNow');
    }

    return `${formattedDate} (${relativeText})`;
  } catch {
    return invalidDateText();
  }
};
