import type { JsonObject, JsonValue } from '@bufbuild/protobuf';
import { timestampDate, type Timestamp } from '@bufbuild/protobuf/wkt';
import { utcCalendarDay } from '@/lib/time/calendar-day.ts';

export const tsToDate = (t?: Timestamp): Date | null => (t ? timestampDate(t) : null);

export const toNum = (v: bigint): number => Number(v);

export const zeroAsNull = (v: number): number | null => (v === 0 ? null : v);

export const tsToIso = (t?: Timestamp): string | null => tsToDate(t)?.toISOString() ?? null;

export const millisToIso = (millis: bigint): string => (millis === 0n ? '' : new Date(Number(millis)).toISOString());

export const isoToMillis = (iso: string): bigint | undefined => (iso === '' ? undefined : BigInt(Date.parse(iso)));

export const tsToUtcDay = (t?: Timestamp): string | null => {
  const date = tsToDate(t);
  return date === null ? null : utcCalendarDay(date);
};

export function definedJsonFields(fields: Readonly<Record<string, JsonValue | undefined>>): JsonObject {
  return Object.fromEntries(
    Object.entries(fields).filter((entry): entry is [string, JsonValue] => entry[1] !== undefined),
  );
}
