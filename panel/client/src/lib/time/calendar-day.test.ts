import test from 'node:test';
import assert from 'node:assert/strict';
import { create } from '@bufbuild/protobuf';
import { TimestampSchema } from '@bufbuild/protobuf/wkt';

import { calendarDayDate, utcCalendarDay } from './calendar-day.ts';
import { tsToUtcDay } from '@/api/proto-ui.ts';

await test('a provider date at UTC midnight stays on its calendar day', () => {
  assert.equal(utcCalendarDay(new Date('2026-09-01T00:00:00Z')), '2026-09-01');
  assert.equal(utcCalendarDay(new Date('2026-09-01T23:59:59Z')), '2026-09-01');
});

await test('a proto timestamp becomes its UTC calendar day', () => {
  const midnight = create(TimestampSchema, { seconds: BigInt(Date.UTC(2026, 8, 1) / 1000) });

  assert.equal(tsToUtcDay(midnight), '2026-09-01');
  assert.equal(tsToUtcDay(undefined), null);
});

await test('a calendar day renders as that day in local time', () => {
  const date = calendarDayDate('2026-09-01');

  assert.ok(date !== null);
  assert.equal(date.getFullYear(), 2026);
  assert.equal(date.getMonth(), 8);
  assert.equal(date.getDate(), 1);
});

await test('anything other than a calendar day is not one', () => {
  assert.equal(calendarDayDate('2026-09-01T00:00:00Z'), null);
  assert.equal(calendarDayDate('Sep 1'), null);
});
