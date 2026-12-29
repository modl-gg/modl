import assert from 'node:assert/strict';
import test from 'node:test';
import type { DurationSetting, OffenseDurations } from '@/features/punishment/punishment-durations.ts';
import {
  LENGTH_MODES,
  lengthAt,
  lengthColumnsOf,
  lengthModeOf,
  pointsAt,
  withLengthAction,
  withLengthAt,
  withLengthMode,
  withLengthUnit,
  withPointsAt,
  withRulesInEffect,
  withStartingLengths,
} from './punishment-type-lengths.ts';
import { newPunishmentDurations, newPunishmentPoints } from './new-punishment-type.ts';
import type { PunishmentTypeConfig } from './punishment-types.ts';

const THREE_DAYS: DurationSetting = { value: 3, unit: 'days', type: 'ban' };
const BANS: OffenseDurations = { first: THREE_DAYS, medium: THREE_DAYS, habitual: { value: 0, unit: 'hours', type: 'permanent ban' } };

const WITHOUT_LENGTHS: PunishmentTypeConfig = {
  id: 6,
  ordinal: 6,
  name: 'Cheating',
  category: 'Gameplay',
  isCustomizable: true,
  staffDescription: '',
  playerDescription: '',
  canBeAltBlocking: true,
  canBeStatWiping: true,
  isAppealable: true,
  singleSeverityPunishment: false,
  permanentUntilUsernameChange: false,
  permanentUntilSkinChange: false,
  voiceScope: null,
  silentByDefault: false,
};

const TYPE: PunishmentTypeConfig = {
  ...WITHOUT_LENGTHS,
  durations: { low: BANS, regular: BANS, severe: BANS },
  points: { low: 1, regular: 2, severe: 3 },
};

await test('each length mode is read back after it is chosen', () => {
  for (const mode of LENGTH_MODES) assert.equal(lengthModeOf(withLengthMode(TYPE, mode)), mode);
});

await test('choosing another length mode and going back keeps every option and length', () => {
  for (const mode of LENGTH_MODES) assert.deepEqual(withLengthMode(withLengthMode(TYPE, mode), 'severity'), TYPE);
});

await test('a type that is permanent until a change saves without alt-blocking and stat-wiping', () => {
  const saved = withRulesInEffect(withLengthMode(TYPE, 'skinChange'));
  assert.equal(saved.canBeAltBlocking, false);
  assert.equal(saved.canBeStatWiping, false);
  assert.deepEqual(lengthColumnsOf(saved), []);
});

await test('lengths by past offenses start with the default lengths and points', () => {
  const type = withStartingLengths(withLengthMode(TYPE, 'offenses'), TYPE);
  assert.deepEqual(lengthColumnsOf(type), ['every']);
  assert.deepEqual(lengthAt(type, 'every', 'first'), { value: 24, unit: 'hours', type: 'mute' });
  assert.equal(pointsAt(type, 'every'), 3);
});

await test('lengths by severity start with the lengths of the category when there are none', () => {
  const saved = { ...WITHOUT_LENGTHS, permanentUntilSkinChange: true };
  const type = withStartingLengths(withLengthMode(saved, 'severity'), saved);
  assert.deepEqual(type.durations, newPunishmentDurations('Gameplay'));
  assert.deepEqual(type.points, newPunishmentPoints('Gameplay'));
});

await test('starting lengths never replace edited points or hide a saved type without lengths', () => {
  const edited = withPointsAt(withStartingLengths(withLengthMode(TYPE, 'offenses'), TYPE), 'every', 0);
  assert.equal(pointsAt(withStartingLengths(edited, TYPE), 'every'), 0);
  assert.equal(lengthAt(withStartingLengths(WITHOUT_LENGTHS, WITHOUT_LENGTHS), 'low', 'first').type, null);
});

await test('one cell changes only its own length or points', () => {
  const week: DurationSetting = { value: 1, unit: 'weeks', type: 'mute' };
  const type = withPointsAt(withLengthAt(TYPE, 'regular', 'medium', week), 'severe', 9);
  assert.deepEqual(lengthAt(type, 'regular', 'medium'), week);
  assert.deepEqual(lengthAt(type, 'low', 'medium'), THREE_DAYS);
  assert.deepEqual(lengthAt(type, 'regular', 'first'), THREE_DAYS);
  assert.deepEqual(type.points, { low: 1, regular: 2, severe: 9 });
});

await test('a length keeps its action when it becomes permanent and gets a length of 1 when it stops being permanent', () => {
  const mute = withLengthUnit({ value: 0, unit: 'hours', type: 'mute' }, 'permanent');
  assert.equal(mute.type, 'permanent mute');
  assert.deepEqual(withLengthUnit(mute, 'weeks'), { value: 1, unit: 'weeks', type: 'mute' });
  assert.equal(withLengthAction(mute, 'ban').type, 'permanent ban');
  assert.equal(withLengthAction(THREE_DAYS, 'mute').type, 'mute');
});

await test('a voice scope is saved only while a length mutes', () => {
  assert.equal(withRulesInEffect({ ...TYPE, voiceScope: 'voice' }).voiceScope, null);
  const muting = withLengthAt(TYPE, 'low', 'first', withLengthAction(THREE_DAYS, 'mute'));
  assert.equal(withRulesInEffect(muting).voiceScope, 'chatAndVoice');
});
