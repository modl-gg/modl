import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';
import { repositoryFile } from '../../../../../../test-support/repository-files.ts';
import { permissionLabelKeys, permissionText } from './permission-labels.ts';
import { punishmentApplyPermission } from '@/app/session/permissions.ts';
import { z } from '@/lib/zod.ts';

const PERMISSION_SERVICE = repositoryFile('backend/src/main/java/gg/modl/backend/role/service/PermissionService.java');

function locale(code: string): Record<string, unknown> {
  return z.record(z.string(), z.unknown()).parse(JSON.parse(readFileSync(new URL(`../../../../locales/${code}.json`, import.meta.url), 'utf8')));
}

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'de',
  fallbackLng: false,
  resources: { en: { translation: locale('en') }, de: { translation: locale('de') } },
  interpolation: { escapeValue: false },
});
const t = i18n.t.bind(i18n);

function grantableCatalogIds(): string[] {
  const source = readFileSync(PERMISSION_SERVICE, 'utf8');
  const constants = new Map(Array.from(source.matchAll(/static final String (\w+) = "([^"]+)";/g), (match) => [match[1] ?? '', match[2] ?? '']));
  const superAdminOnly = new Set(Array.from(source.matchAll(/new Permission\((\w+), [^\n]*, true\),?$/gm), (match) => match[1] ?? ''));
  return Array.from(source.matchAll(/new Permission\((\w+), "/g), (match) => match[1] ?? '')
    .filter((constant) => !superAdminOnly.has(constant))
    .map((constant) => constants.get(constant) ?? `unresolved ${constant}`);
}

await test('every grantable permission of the backend catalog has a name and description in every locale', () => {
  const ids = grantableCatalogIds();
  assert.ok(ids.length > 30);
  const missing = ids.flatMap((id) => {
    const keys = permissionLabelKeys(id);
    if (keys === undefined) return [`${id} (no label keys)`];
    return ['en', 'de'].flatMap((lng) => [keys.nameKey, keys.descriptionKey]
      .filter((key) => !i18n.exists(key, { lng }))
      .map((key) => `${id} (${lng} ${key})`));
  });
  assert.deepEqual(missing, []);
});

await test('a catalog permission shows the viewer language instead of the backend text', () => {
  const text = permissionText({ id: 'punishment.modify.options', name: 'Toggle Options', description: 'Toggle alt-blocking, stat-wipe, and voice options' }, t);
  assert.notEqual(text.name, 'Toggle Options');
  assert.equal(text.name, t('settings.roles.permissionName.punishmentModifyOptions'));
  assert.equal(text.description, t('settings.roles.permissionDescription.punishmentModifyOptions'));
});

await test('a punishment type permission keeps the backend text, which names the stored type', () => {
  const applyBan = { id: punishmentApplyPermission(3), name: 'Apply Ban', description: 'Permission to apply Ban punishments' };
  assert.equal(permissionLabelKeys(applyBan.id), undefined);
  assert.deepEqual(permissionText(applyBan, t), { name: applyBan.name, description: applyBan.description });
});
