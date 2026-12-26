import test from 'node:test';
import assert from 'node:assert/strict';

import { resolveLanguage } from './languages.ts';

await test('the language of the user wins over the default of the server', () => {
  assert.equal(resolveLanguage('de', 'fr'), 'de');
});

await test('without an own choice the default of the server is used', () => {
  assert.equal(resolveLanguage('', 'fr'), 'fr');
  assert.equal(resolveLanguage(undefined, 'fr'), 'fr');
  assert.equal(resolveLanguage(null, 'fr'), 'fr');
});

await test('a language that the panel does not have is skipped', () => {
  assert.equal(resolveLanguage('xx', 'fr'), 'fr');
  assert.equal(resolveLanguage('xx', 'yy'), 'en');
});
