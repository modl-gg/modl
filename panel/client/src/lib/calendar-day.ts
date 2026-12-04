const CALENDAR_DAY_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;

export function utcCalendarDay(instant: Date): string {
  return instant.toISOString().slice(0, 10);
}

export function calendarDayDate(day: string): Date | null {
  const match = CALENDAR_DAY_PATTERN.exec(day);
  if (match === null) {
    return null;
  }
  return new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
}
