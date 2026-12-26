import test from 'node:test';
import assert from 'node:assert/strict';
import { typedPunishmentId } from './punishment-id.ts';

await test('an imported punishment id keeps its lower case', () => {
  assert.equal(typedPunishmentId('litebans-ban-12'), 'litebans-ban-12');
});

await test('spaces around and inside a pasted punishment id are dropped', () => {
  assert.equal(typedPunishmentId(' ABCD EFGH\n'), 'ABCDEFGH');
});

await test('the hash sign that ban messages show before the id is dropped', () => {
  assert.equal(typedPunishmentId('#litebans-ban-12'), 'litebans-ban-12');
  assert.equal(typedPunishmentId(' #ABCD1234'), 'ABCD1234');
});
