import test from 'node:test';
import assert from 'node:assert/strict';

import { relativeTimeTier, signedRelativeTimeTier } from './relative-time.ts';

const MINUTE = 60 * 1000;
const DAY = 24 * 60 * MINUTE;

await test('less than a minute, or a future time, is just now', () => {
  assert.deepEqual(relativeTimeTier(59 * 1000), { kind: 'justNow' });
  assert.deepEqual(relativeTimeTier(-DAY), { kind: 'justNow' });
});

await test('minutes, hours, and days come before weeks', () => {
  assert.deepEqual(relativeTimeTier(5 * MINUTE), { kind: 'relative', value: 5, unit: 'minute' });
  assert.deepEqual(relativeTimeTier(3 * 60 * MINUTE), { kind: 'relative', value: 3, unit: 'hour' });
  assert.deepEqual(relativeTimeTier(6 * DAY), { kind: 'relative', value: 6, unit: 'day' });
});

await test('29 days is 4 weeks and 30 days is 1 month', () => {
  assert.deepEqual(relativeTimeTier(29 * DAY), { kind: 'relative', value: 4, unit: 'week' });
  assert.deepEqual(relativeTimeTier(30 * DAY), { kind: 'relative', value: 1, unit: 'month' });
});

await test('360 to 364 days is 12 months and 365 days is 1 year', () => {
  for (const days of [360, 362, 364]) {
    assert.deepEqual(relativeTimeTier(days * DAY), { kind: 'relative', value: 12, unit: 'month' }, `${String(days)} days`);
  }
  assert.deepEqual(relativeTimeTier(365 * DAY), { kind: 'relative', value: 1, unit: 'year' });
  assert.deepEqual(relativeTimeTier(800 * DAY), { kind: 'relative', value: 2, unit: 'year' });
});

await test('a time ahead and a time behind use the same units with their own sign', () => {
  const deltas: readonly (readonly [number, number, Intl.RelativeTimeFormatUnit])[] = [
    [400 * DAY, 1, 'year'],
    [13 * DAY, 1, 'week'],
    [3 * 60 * MINUTE, 3, 'hour'],
  ];
  for (const [delta, value, unit] of deltas) {
    assert.deepEqual(signedRelativeTimeTier(delta), { kind: 'relative', value, unit });
    assert.deepEqual(signedRelativeTimeTier(-delta), { kind: 'relative', value: -value, unit });
  }
  assert.deepEqual(signedRelativeTimeTier(30 * 1000), { kind: 'justNow' });
  assert.deepEqual(signedRelativeTimeTier(-30 * 1000), { kind: 'justNow' });
});
