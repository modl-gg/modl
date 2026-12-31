import test from 'node:test';
import assert from 'node:assert/strict';
import { directionBetween, movesUnder } from './page-moves.ts';

const settings = movesUnder('/panel/settings');
const roles = movesUnder('/panel/settings/roles');

await test('going deeper slides forward, going up slides back, and staying level stays still', () => {
  assert.equal(directionBetween(0, 1), 'forward');
  assert.equal(directionBetween(2, 0), 'back');
  assert.equal(directionBetween(1, 1), null);
  assert.equal(directionBetween(null, 1), null);
  assert.equal(directionBetween(0, null), null);
});

await test('a page below a path is deeper than the path', () => {
  assert.equal(settings('/panel/settings', '/panel/settings/roles'), 'forward');
  assert.equal(settings('/panel/settings/roles/moderator', '/panel/settings'), 'back');
  assert.equal(roles('/panel/settings/roles/moderator', '/panel/settings/roles'), 'back');
});

await test('a page somewhere else does not slide', () => {
  assert.equal(roles('/panel/settings', '/panel/settings/roles'), null);
  assert.equal(roles('/panel/settings/roles-and-more', '/panel/settings/roles'), null);
});
