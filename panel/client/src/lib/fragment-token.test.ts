import test from 'node:test';
import assert from 'node:assert/strict';
import { fragmentToken } from './fragment-token.ts';

await test('the token is read from the fragment of a link', () => {
  assert.equal(fragmentToken('#token=a.B_c-9~'), 'a.B_c-9~');
  assert.equal(fragmentToken('#next=1&token=abc'), 'abc');
});

await test('a fragment without a token gives an empty token', () => {
  assert.equal(fragmentToken(''), '');
  assert.equal(fragmentToken('#'), '');
  assert.equal(fragmentToken('#section'), '');
  assert.equal(fragmentToken('#token='), '');
});
