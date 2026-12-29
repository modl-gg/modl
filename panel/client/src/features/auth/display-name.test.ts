import test from 'node:test';
import assert from 'node:assert/strict';
import { DISPLAY_NAME_MAX_LENGTH, isValidDisplayName } from './display-name.ts';

await test('the display name limit is the one the profile request enforces', () => {
  assert.equal(DISPLAY_NAME_MAX_LENGTH, 64);
});

await test('a display name is required', () => {
  assert.equal(isValidDisplayName(''), false);
  assert.equal(isValidDisplayName('   '), false);
  assert.equal(isValidDisplayName(' Owner '), true);
});

await test('a display name is limited to the server length, counted in characters after trimming', () => {
  assert.equal(isValidDisplayName('x'.repeat(DISPLAY_NAME_MAX_LENGTH)), true);
  assert.equal(isValidDisplayName('x'.repeat(DISPLAY_NAME_MAX_LENGTH + 1)), false);
  assert.equal(isValidDisplayName(`  ${'x'.repeat(DISPLAY_NAME_MAX_LENGTH)}  `), true);
  assert.equal(isValidDisplayName('\u{1F600}'.repeat(DISPLAY_NAME_MAX_LENGTH)), true);
  assert.equal(isValidDisplayName('\u{1F600}'.repeat(DISPLAY_NAME_MAX_LENGTH + 1)), false);
});
