import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';
import { z } from '@/lib/zod.ts';

import { punishmentOptionBadges, type PunishmentOptionFlags } from './punishment-option-badges.ts';

const englishLocale = z.record(z.string(), z.unknown()).parse(
  JSON.parse(readFileSync(new URL('../../locales/en.json', import.meta.url), 'utf8'))
);

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'en',
  resources: { en: { translation: englishLocale } },
  interpolation: { escapeValue: false },
});

function labelKeys(options: PunishmentOptionFlags): string[] {
  return punishmentOptionBadges(options).map((badge) => badge.labelKey);
}

await test('a silent punishment shows the silent option', () => {
  assert.deepEqual(labelKeys({ silent: true }), ['punishment.silent']);
});

await test('every option chosen at issue time gets a badge, in a fixed order', () => {
  assert.deepEqual(
    labelKeys({ silent: true, statWiping: true, altBlocking: true }),
    ['punishment.altBlocking', 'punishment.statWiping', 'punishment.silent'],
  );
});

await test('a punishment without options shows no option badge', () => {
  assert.deepEqual(labelKeys({ silent: false, altBlocking: false }), []);
  assert.deepEqual(labelKeys({}), []);
});

await test('every option badge label is a locale key', () => {
  for (const { labelKey } of punishmentOptionBadges({ altBlocking: true, statWiping: true, silent: true })) {
    assert.ok(i18n.exists(labelKey), labelKey);
  }
});
