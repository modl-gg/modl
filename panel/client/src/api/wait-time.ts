type WaitUnit = 'second' | 'minute' | 'hour';

const SECONDS_PER_MINUTE = 60;
const SECONDS_PER_HOUR = 60 * SECONDS_PER_MINUTE;

function inUnit(amount: number, unit: WaitUnit, language: string): string {
  return new Intl.NumberFormat(language, { style: 'unit', unit, unitDisplay: 'long' }).format(amount);
}

export function waitTimeText(seconds: number, language: string): string {
  if (seconds < 2 * SECONDS_PER_MINUTE) return inUnit(Math.ceil(seconds), 'second', language);
  if (seconds < 2 * SECONDS_PER_HOUR) return inUnit(Math.ceil(seconds / SECONDS_PER_MINUTE), 'minute', language);
  return inUnit(Math.ceil(seconds / SECONDS_PER_HOUR), 'hour', language);
}
