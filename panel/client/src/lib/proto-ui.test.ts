import test from 'node:test';
import assert from 'node:assert/strict';

import { isoToMillis, millisToIso } from './proto-ui.ts';

await test('an edit time goes back to the server exactly as it came', () => {
  const updatedAt = 1_781_532_000_123n;
  assert.equal(isoToMillis(millisToIso(updatedAt)), updatedAt);
});

await test('a record without an edit time sends none', () => {
  assert.equal(millisToIso(0n), '');
  assert.equal(isoToMillis(''), undefined);
});
