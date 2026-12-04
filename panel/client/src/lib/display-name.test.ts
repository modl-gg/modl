import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { DISPLAY_NAME_MAX_LENGTH, isValidDisplayName } from './display-name.ts';

const AUTH_PROTO = new URL('../../../../proto/proto/modl/v1/auth.proto', import.meta.url);
const PROFILE_USERNAME_RULE = /message PanelUpdateProfileRequest \{\s*optional string username = 1 \[\(buf\.validate\.field\)\.string\.max_len = (\d+)\];/;

await test('the display name limit is the one the profile request enforces', () => {
  const rule = PROFILE_USERNAME_RULE.exec(readFileSync(AUTH_PROTO, 'utf8'));
  assert.equal(Number(rule?.[1]), DISPLAY_NAME_MAX_LENGTH);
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
