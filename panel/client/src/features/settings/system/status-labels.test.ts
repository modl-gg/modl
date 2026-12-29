import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';
import { repositoryFile } from '../../../../../test-support/repository-files.ts';
import { STATUS_ITEM_KEYS, STATUS_SECTION_IDS, statusItemLabel, statusItemLabelKey, statusSectionTitle, statusSectionTitleKey } from './status-labels.ts';
import { z } from '@/lib/zod.ts';

const STATUS_PACKAGE = 'backend/src/main/java/gg/modl/backend/status';

function locale(code: string): Record<string, unknown> {
  return z.record(z.string(), z.unknown()).parse(JSON.parse(readFileSync(new URL(`../../../locales/${code}.json`, import.meta.url), 'utf8')));
}

function backendIds(file: string, pattern: RegExp): string[] {
  return Array.from(readFileSync(repositoryFile(`${STATUS_PACKAGE}/${file}`), 'utf8').matchAll(pattern), (match) => match[1] ?? '');
}

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'ru',
  fallbackLng: false,
  resources: { en: { translation: locale('en') }, ru: { translation: locale('ru') } },
  interpolation: { escapeValue: false },
});
const t = i18n.t.bind(i18n);

await test('the panel knows every status item and section the backend reports', () => {
  assert.deepEqual([...STATUS_ITEM_KEYS].sort(), backendIds('StatusItem.java', /^\s+[A-Z_]+\("([^"]+)", StatusSection\./gm).sort());
  assert.deepEqual([...STATUS_SECTION_IDS].sort(), backendIds('StatusSection.java', /^\s+[A-Z_]+\("([^"]+)", "/gm).sort());
});

await test('every status item and section has a label in every locale', () => {
  const keys = [...STATUS_ITEM_KEYS.map(statusItemLabelKey), ...STATUS_SECTION_IDS.map(statusSectionTitleKey)];
  const missing = ['en', 'ru'].flatMap((lng) => keys.filter((key) => key === undefined || !i18n.exists(key, { lng })).map((key) => `${lng} ${key ?? 'none'}`));
  assert.deepEqual(missing, []);
});

await test('known items and sections show the viewer language, unknown ones the backend text', () => {
  assert.equal(statusItemLabel({ key: 'instance.os', label: 'Operating system' }, t), t('settings.status.item.instance.os'));
  assert.notEqual(statusItemLabel({ key: 'instance.os', label: 'Operating system' }, t), 'Operating system');
  assert.equal(statusSectionTitle('network', t), t('settings.status.section.network'));
  assert.equal(statusItemLabel({ key: 'future.item', label: 'Future item' }, t), 'Future item');
  assert.equal(statusSectionTitle('future', t), 'future');
});
