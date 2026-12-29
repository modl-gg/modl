import test from 'node:test';
import assert from 'node:assert/strict';

import { punishmentApplyPermission } from '@/app/session/permissions.ts';
import {
  categorizePunishmentTypes,
  hasPunishmentTypes,
  permittedPunishmentTypes,
  punishmentCategorySections,
} from './punishment-categories.ts';
import { PUNISHMENT_CATEGORY_LABEL_KEYS } from '../punishment-category-labels.ts';
import type { PunishmentTypeConfig } from './punishment-preview.ts';

const CONFIGURED_TYPES: readonly PunishmentTypeConfig[] = [
  { id: 6, ordinal: 6, name: 'Chat Abuse', category: 'Social' },
  { id: 8, ordinal: 8, name: 'Team Abuse', category: 'Gameplay' },
];

const MANUAL_MUTE_ORDINAL = 1;

function permittedWith(granted: readonly string[]) {
  return permittedPunishmentTypes(categorizePunishmentTypes(CONFIGURED_TYPES), (permission) => granted.includes(permission));
}

function sectionSummary(granted: readonly string[]) {
  return punishmentCategorySections(permittedWith(granted)).map((section) => ({
    labelKey: section.labelKey,
    names: section.types.map((type) => type.name),
  }));
}

await test('staff without an apply permission get no category and no punishment type', () => {
  const permitted = permittedWith(['punishment.view']);
  assert.deepEqual(punishmentCategorySections(permitted), []);
  assert.equal(hasPunishmentTypes(permitted), false);
});

await test('a category without a permitted type is left out', () => {
  assert.deepEqual(sectionSummary([punishmentApplyPermission(MANUAL_MUTE_ORDINAL)]), [
    { labelKey: PUNISHMENT_CATEGORY_LABEL_KEYS.administrative, names: ['Manual Mute'] },
  ]);
  assert.equal(hasPunishmentTypes(permittedWith([punishmentApplyPermission(MANUAL_MUTE_ORDINAL)])), true);
});

await test('categories keep the administrative, social, and gameplay order', () => {
  const granted = [punishmentApplyPermission(8), punishmentApplyPermission(6), punishmentApplyPermission(0)];
  assert.deepEqual(sectionSummary(granted), [
    { labelKey: PUNISHMENT_CATEGORY_LABEL_KEYS.administrative, names: ['Kick'] },
    { labelKey: PUNISHMENT_CATEGORY_LABEL_KEYS.social, names: ['Chat Abuse'] },
    { labelKey: PUNISHMENT_CATEGORY_LABEL_KEYS.gameplay, names: ['Team Abuse'] },
  ]);
});
