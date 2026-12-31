import test from 'node:test';
import assert from 'node:assert/strict';
import { depthUnder, slideDirection } from './page-depth.ts';

const roles = depthUnder('/panel/settings/roles');

await test('a page counts how far it is below its list', () => {
  assert.equal(roles('/panel/settings/roles'), 0);
  assert.equal(roles('/panel/settings/roles/moderator'), 1);
  assert.equal(depthUnder('/panel/settings')('/panel/settings/roles/moderator'), 2);
});

await test('a page somewhere else has no depth', () => {
  assert.equal(roles('/panel/settings'), null);
  assert.equal(roles('/panel/settings/roles-and-more'), null);
});

await test('opening slides forward, going up slides back, and anything else stays still', () => {
  assert.equal(slideDirection(0, 1), 'forward');
  assert.equal(slideDirection(2, 0), 'back');
  assert.equal(slideDirection(1, 1), null);
  assert.equal(slideDirection(null, 1), null);
  assert.equal(slideDirection(0, null), null);
});
