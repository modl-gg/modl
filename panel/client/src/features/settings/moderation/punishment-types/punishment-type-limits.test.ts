import test from 'node:test';
import assert from 'node:assert/strict';
import type { DurationSetting, OffenseDurations } from '@/features/punishment/punishment-durations.ts';

import {
  DURATION_VALUE_RANGE,
  PUNISHMENT_POINTS_RANGE,
  PUNISHMENT_TYPE_NAME_MAX_LENGTH,
  allHaveEnforceableLength,
  hasEnforceableLength,
  hasLength,
  isValidPunishmentTypeName,
  wholeNumberInputValue,
} from './punishment-type-limits.ts';

await test('an emptied input means zero', () => {
  assert.equal(wholeNumberInputValue('', DURATION_VALUE_RANGE), 0);
  assert.equal(wholeNumberInputValue('  ', PUNISHMENT_POINTS_RANGE), 0);
});

await test('only whole numbers the wire and the server accept are taken', () => {
  assert.equal(wholeNumberInputValue('1.5', DURATION_VALUE_RANGE), null);
  assert.equal(wholeNumberInputValue('-3', DURATION_VALUE_RANGE), null);
  assert.equal(wholeNumberInputValue('1e12', DURATION_VALUE_RANGE), null);
  assert.equal(wholeNumberInputValue('100000001', DURATION_VALUE_RANGE), null);
  assert.equal(wholeNumberInputValue('100000000', DURATION_VALUE_RANGE), 100_000_000);
  assert.equal(wholeNumberInputValue('42', DURATION_VALUE_RANGE), 42);
});

await test('points stay between zero and one thousand', () => {
  assert.equal(wholeNumberInputValue('-1', PUNISHMENT_POINTS_RANGE), null);
  assert.equal(wholeNumberInputValue('1001', PUNISHMENT_POINTS_RANGE), null);
  assert.equal(wholeNumberInputValue('1000', PUNISHMENT_POINTS_RANGE), 1000);
});

await test('a mute or ban needs a length of at least one, a permanent kind needs none', () => {
  assert.equal(hasEnforceableLength({ value: 0, unit: 'days', type: 'mute' }), false);
  assert.equal(hasEnforceableLength({ value: 0, unit: 'hours', type: 'ban' }), false);
  assert.equal(hasEnforceableLength({ value: 1, unit: 'seconds', type: 'ban' }), true);
  assert.equal(hasEnforceableLength({ value: 0, unit: 'days', type: 'permanent mute' }), true);
  assert.equal(hasEnforceableLength({ value: 0, unit: 'days', type: 'permanent ban' }), true);
});

await test('a length without a kind is not enforceable', () => {
  assert.equal(hasLength({ value: 3, unit: 'days', type: null }), true);
  assert.equal(hasEnforceableLength({ value: 3, unit: 'days', type: null }), false);
});

await test('one cleared offense level refuses the whole set of durations', () => {
  const sevenDays: DurationSetting = { value: 7, unit: 'days', type: 'ban' };
  const cleared: DurationSetting = { value: 0, unit: 'days', type: 'mute' };
  const complete: OffenseDurations = { first: sevenDays, medium: sevenDays, habitual: sevenDays };
  assert.equal(allHaveEnforceableLength([complete, complete]), true);
  assert.equal(allHaveEnforceableLength([complete, { ...complete, habitual: cleared }]), false);
  assert.equal(allHaveEnforceableLength([]), true);
});

await test('a punishment type name is required and limited in length', () => {
  assert.equal(isValidPunishmentTypeName(''), false);
  assert.equal(isValidPunishmentTypeName('   '), false);
  assert.equal(isValidPunishmentTypeName('x'.repeat(PUNISHMENT_TYPE_NAME_MAX_LENGTH + 1)), false);
  assert.equal(isValidPunishmentTypeName('x'.repeat(PUNISHMENT_TYPE_NAME_MAX_LENGTH)), true);
  assert.equal(isValidPunishmentTypeName(' Cheating '), true);
  assert.equal(isValidPunishmentTypeName('\u{1F600}'.repeat(PUNISHMENT_TYPE_NAME_MAX_LENGTH)), true);
  assert.equal(isValidPunishmentTypeName('\u{1F600}'.repeat(PUNISHMENT_TYPE_NAME_MAX_LENGTH + 1)), false);
});
