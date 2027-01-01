import test from 'node:test';
import assert from 'node:assert/strict';
import { CREATOR_NAME_MAX_LENGTH, isValidCreatorName } from './ticket-limits.ts';

await test('a name on a web form is written like a Minecraft name', () => {
  assert.equal(CREATOR_NAME_MAX_LENGTH, 16);
  for (const name of ['a', 'PixelPanda_2', 'x'.repeat(16)]) assert.equal(isValidCreatorName(name), true, name);
  for (const name of ['', ' ', 'Admin on latest', 'x'.repeat(17), 'Zoë', 'a.b', 'a\n', 'a\u200b', 'а']) assert.equal(isValidCreatorName(name), false, name);
});
