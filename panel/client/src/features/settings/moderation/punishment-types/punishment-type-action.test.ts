import assert from 'node:assert/strict';
import test from 'node:test';
import type { DurationKind, OffenseDurations } from '@/features/punishment/punishment-durations.ts';
import { punishmentTypeActions } from './punishment-type-action.ts';

const CUSTOM = { ordinal: 6, permanentUntilUsernameChange: false, permanentUntilSkinChange: false, singleSeverityPunishment: false };

function offenses(first: DurationKind, later: DurationKind): OffenseDurations {
  const setting = (type: DurationKind) => ({ value: 1, unit: 'days', type }) as const;
  return { first: setting(first), medium: setting(later), habitual: setting(later) };
}

await test('core types show what they do, and a blacklist is a ban', () => {
  const actions = [0, 1, 2, 3, 4, 5].map((ordinal) => punishmentTypeActions({ ...CUSTOM, ordinal }));
  assert.deepEqual(actions, [['kick'], ['mute'], ['ban'], ['ban'], ['ban'], ['ban']]);
});

await test('a custom type shows the actions of the lengths it uses', () => {
  const bans = offenses('ban', 'permanent ban');
  const mutes = offenses('mute', 'permanent mute');
  assert.deepEqual(punishmentTypeActions({ ...CUSTOM, durations: { low: mutes, regular: mutes, severe: mutes } }), ['mute']);
  assert.deepEqual(punishmentTypeActions({ ...CUSTOM, durations: { low: mutes, regular: mutes, severe: bans } }), ['ban', 'mute']);
  assert.deepEqual(punishmentTypeActions({
    ...CUSTOM,
    singleSeverityPunishment: true,
    singleSeverityDurations: bans,
    durations: { low: mutes, regular: mutes, severe: mutes },
  }), ['ban']);
  assert.deepEqual(punishmentTypeActions(CUSTOM), []);
});

await test('a type that is permanent until a change is a ban', () => {
  assert.deepEqual(punishmentTypeActions({ ...CUSTOM, permanentUntilSkinChange: true }), ['ban']);
});
