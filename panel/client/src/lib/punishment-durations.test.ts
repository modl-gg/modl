import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { create } from '@bufbuild/protobuf';

import { OffenseLevelDurationsSchema, PunishmentDurationsSchema } from '@proto/modl/v1/settings_pb.ts';
import {
  UNSET_OFFENSE_DURATIONS,
  UNSET_SEVERITY_DURATIONS,
  offersVoiceScope,
  requiredDurations,
  toOffenseDurations,
  toOffenseDurationsInit,
  toSeverityDurations,
  toSeverityDurationsInit,
  type MuteRules,
} from './punishment-durations.ts';

const CUSTOM_TYPE: MuteRules = {
  isCustomizable: true,
  voiceScope: null,
  permanentUntilUsernameChange: false,
  permanentUntilSkinChange: false,
  singleSeverityPunishment: false,
};

const ONE_DAY_MUTE = { value: 1, unit: 'days', type: 'mute' };

function offenseDurations(kinds: readonly (string | undefined)[]) {
  const [first, medium, habitual] = kinds.map((type) => (type === undefined || type === 'none' ? undefined : { value: 1, unit: 'days', type }));
  return toOffenseDurations(create(OffenseLevelDurationsSchema, { first, medium, habitual }));
}

await test('a missing duration has no kind and stays missing when saved', () => {
  const durations = toOffenseDurations(create(OffenseLevelDurationsSchema, { first: ONE_DAY_MUTE }));

  assert.equal(durations.first.type, 'mute');
  assert.equal(durations.medium.type, null);
  assert.deepEqual(toOffenseDurationsInit(durations), { first: ONE_DAY_MUTE, medium: undefined, habitual: undefined });
});

await test('stored durations survive the trip through the panel', () => {
  const stored = create(PunishmentDurationsSchema, {
    low: { first: ONE_DAY_MUTE, medium: { value: 0, unit: 'hours', type: 'permanent ban' } },
    severe: { habitual: { value: 3, unit: 'weeks', type: 'ban' } },
  });

  const saved = create(PunishmentDurationsSchema, toSeverityDurationsInit(toSeverityDurations(stored)));

  assert.deepEqual(saved.low, stored.low);
  assert.deepEqual(saved.severe, stored.severe);
  assert.deepEqual(saved.regular, create(OffenseLevelDurationsSchema));
});

await test('a type without any duration offers no voice scope', () => {
  assert.equal(offersVoiceScope(CUSTOM_TYPE), false);
  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, durations: UNSET_SEVERITY_DURATIONS }), false);
});

await test('single severity durations count only when they exist', () => {
  const mute = offenseDurations(['mute', 'mute', 'mute']);
  const ban = offenseDurations(['ban', 'ban', 'ban']);
  const durations = { low: mute, regular: mute, severe: mute };

  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, durations, singleSeverityPunishment: true }), true);
  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, durations, singleSeverityPunishment: true, singleSeverityDurations: ban }), false);
  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, durations, singleSeverityDurations: ban }), true);
  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, durations, permanentUntilSkinChange: true }), false);
});

await test('a core type offers a voice scope exactly when the backend sent one', () => {
  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, isCustomizable: false, voiceScope: 'chat' }), true);
  assert.equal(offersVoiceScope({ ...CUSTOM_TYPE, isCustomizable: false }), false);
});

await test('the durations the dialog asks for follow the chosen scale', () => {
  assert.deepEqual(requiredDurations(CUSTOM_TYPE), Array.from({ length: 3 }, () => UNSET_OFFENSE_DURATIONS));
  assert.deepEqual(requiredDurations({ ...CUSTOM_TYPE, singleSeverityPunishment: true }), [UNSET_OFFENSE_DURATIONS]);
  assert.deepEqual(requiredDurations({ ...CUSTOM_TYPE, permanentUntilUsernameChange: true }), []);
});

const PRODUCES_MUTES_GOLDEN = fileURLToPath(
  new URL('../../../../backend/src/test/resources/golden/produces-mutes.txt', import.meta.url),
);

await test('a custom draft offers a voice scope in every case the backend golden calls a mute', () => {
  const rows = readFileSync(PRODUCES_MUTES_GOLDEN, 'utf8').split('\n').filter((row) => row.startsWith('true\t'));
  assert.ok(rows.length > 0);
  for (const row of rows) {
    const [, , kinds, expected] = row.split('\t');
    assert.ok(kinds !== undefined && expected !== undefined, row);
    const type: MuteRules = kinds === '-'
      ? CUSTOM_TYPE
      : { ...CUSTOM_TYPE, singleSeverityPunishment: true, singleSeverityDurations: offenseDurations(kinds.split(',')) };
    assert.equal(offersVoiceScope(type), expected === 'true', row);
  }
});
