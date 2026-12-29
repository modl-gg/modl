import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';

import { formatCompactDuration, formatPunishmentDuration } from './compact-duration.ts';
import { z } from '../zod.ts';

const englishLocale = z.record(z.string(), z.unknown()).parse(
  JSON.parse(readFileSync(new URL('../../locales/en.json', import.meta.url), 'utf8'))
);

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'en',
  resources: { en: { translation: englishLocale } },
  interpolation: { escapeValue: false },
});
const t = i18n.t.bind(i18n);

const SECOND = 1000;
const MINUTE = 60 * SECOND;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

await test('a duration shows its two largest units and leaves out an empty second one', () => {
  const expectations: readonly (readonly [number, string])[] = [
    [0, '0s'],
    [59 * SECOND, '59s'],
    [90 * SECOND, '1m 30s'],
    [2 * HOUR, '2h'],
    [2 * HOUR + 5 * MINUTE, '2h 5m'],
    [DAY, '1d'],
    [DAY + 3 * HOUR, '1d 3h'],
  ];
  for (const [durationMs, expected] of expectations) {
    assert.equal(formatCompactDuration(durationMs, t), expected);
  }
});

await test('a negative duration reads like its absolute value', () => {
  assert.equal(formatCompactDuration(-90 * SECOND, t), '1m 30s');
});

await test('a punishment without a length is permanent', () => {
  assert.equal(formatPunishmentDuration(0, t), 'Permanent');
  assert.equal(formatPunishmentDuration(-1, t), 'Permanent');
  assert.equal(formatPunishmentDuration(2 * HOUR, t), '2h');
});
