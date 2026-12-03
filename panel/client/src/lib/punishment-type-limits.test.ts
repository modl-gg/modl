import test from 'node:test';
import assert from 'node:assert/strict';

import {
  DURATION_VALUE_RANGE,
  PUNISHMENT_POINTS_RANGE,
  PUNISHMENT_TYPE_NAME_MAX_LENGTH,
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

await test('a punishment type name is required and limited in length', () => {
  assert.equal(isValidPunishmentTypeName(''), false);
  assert.equal(isValidPunishmentTypeName('   '), false);
  assert.equal(isValidPunishmentTypeName('x'.repeat(PUNISHMENT_TYPE_NAME_MAX_LENGTH + 1)), false);
  assert.equal(isValidPunishmentTypeName('x'.repeat(PUNISHMENT_TYPE_NAME_MAX_LENGTH)), true);
  assert.equal(isValidPunishmentTypeName(' Cheating '), true);
});
