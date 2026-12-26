import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';

import { z } from '../../lib/zod.ts';
import { auditDuration, auditTimeLeft, staffPunishmentDuration } from './audit-format.ts';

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

const NOW = Date.UTC(2026, 0, 10, 12);
const HOUR = 3_600_000;

await test('a punishment without a length is permanent', () => {
  assert.equal(auditDuration(null, t), 'Permanent');
  assert.equal(auditDuration(0, t), 'Permanent');
  assert.equal(auditDuration(26 * HOUR, t), '1d 2h');
});

await test('a punishment that enforces nothing has no length', () => {
  assert.equal(staffPunishmentDuration({ enforced: false, durationMs: null }, t), '--');
  assert.equal(staffPunishmentDuration({ enforced: true, durationMs: null }, t), 'Permanent');
  assert.equal(staffPunishmentDuration({ enforced: true, durationMs: HOUR }, t), '1h');
});

await test('the time left counts down to the last second', () => {
  assert.equal(auditTimeLeft(null, NOW, t), 'Permanent');
  assert.equal(auditTimeLeft(new Date(NOW + 26 * HOUR), NOW, t), '1d 2h left');
  assert.equal(auditTimeLeft(new Date(NOW + 30_000), NOW, t), '30s left');
  assert.equal(auditTimeLeft(new Date(NOW), NOW, t), 'Expiring');
});
