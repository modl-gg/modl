import test from 'node:test';
import assert from 'node:assert/strict';
import { exactPlayerMatch, extractPlayerIdentifier, isPlayerUuid, isSearchablePlayerName } from './player-lookup.ts';

const BOBBY = { uuid: '11111111-1111-1111-1111-111111111111', username: 'Bobby123' };
const BOB = { uuid: '22222222-2222-2222-2222-222222222222', username: 'Bob' };

await test('a contains match that is not the same name is not a match', () => {
  assert.equal(exactPlayerMatch([BOBBY], 'Bob'), null);
});

await test('names match exactly, ignoring case', () => {
  assert.deepEqual(exactPlayerMatch([BOBBY, BOB], 'bob'), BOB);
});

await test('a result without a uuid is never a match', () => {
  assert.equal(exactPlayerMatch([{ uuid: '', username: 'Bob' }], 'Bob'), null);
});

await test('the identifier drops a trailing parenthesized part', () => {
  assert.equal(extractPlayerIdentifier('Steve (offline) extra'), 'Steve');
  assert.equal(extractPlayerIdentifier('  Alex  '), 'Alex');
});

await test('uuids are recognized with and without dashes', () => {
  assert.equal(isPlayerUuid(BOB.uuid), true);
  assert.equal(isPlayerUuid(BOB.uuid.replaceAll('-', '')), true);
  assert.equal(isPlayerUuid('Bob'), false);
});

await test('names shorter than two characters are not searched', () => {
  assert.equal(isSearchablePlayerName('a'), false);
  assert.equal(isSearchablePlayerName(' a '), false);
  assert.equal(isSearchablePlayerName('ab'), true);
});
