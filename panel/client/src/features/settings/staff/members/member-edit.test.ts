import assert from 'node:assert/strict';
import test from 'node:test';
import { assignedPlayerOf, changesOf, hasChanges, typedNameOf } from './member-edit.ts';

const LINKED = { username: 'Lena', role: 'Helper', assignedMinecraftUuid: 'uuid-1', assignedMinecraftUsername: 'lenaa_' };
const UNLINKED = { username: 'Ivo', role: 'Helper' };
const PLAYER = { uuid: 'uuid-2', username: 'ivoski' };

await test('only what differs from the saved member is sent', () => {
  assert.deepEqual(
    changesOf(LINKED, { role: { from: 'Helper', to: 'Moderator' }, player: { from: 'uuid-1', to: { uuid: 'uuid-1', username: 'lenaa_' } } }),
    { role: 'Moderator' },
  );
  assert.deepEqual(changesOf(LINKED, { role: { from: 'Helper', to: 'Helper' }, player: { from: 'uuid-1', to: PLAYER } }), { player: PLAYER });
  assert.deepEqual(changesOf(LINKED, { player: { from: 'uuid-1', to: null } }), { player: null });
});

await test('a new name is sent trimmed, and dropped once someone else renamed the member', () => {
  const edit = { username: { from: 'Lena', to: ' Lena K. ' } };
  assert.deepEqual(changesOf(LINKED, edit), { username: 'Lena K.' });
  assert.equal(typedNameOf(LINKED, edit), ' Lena K. ');
  assert.equal(hasChanges(changesOf(LINKED, { username: { from: 'Lena', to: 'Lena ' } })), false);
  assert.equal(changesOf(LINKED, { username: { from: 'Lena', to: '' } }).username, '');
  const renamed = { ...LINKED, username: 'Helena' };
  assert.equal(hasChanges(changesOf(renamed, edit)), false);
  assert.equal(typedNameOf(renamed, edit), 'Helena');
});

await test('an untouched or undone edit changes nothing', () => {
  assert.equal(hasChanges(changesOf(LINKED, {})), false);
  assert.equal(hasChanges(changesOf(UNLINKED, { role: { from: 'Helper', to: 'Helper' }, player: { from: undefined, to: null } })), false);
  assert.equal(hasChanges(changesOf(LINKED, { player: { from: 'uuid-1', to: null } })), true);
});

await test('an edit is dropped once someone else changed the same thing', () => {
  const promoted = { ...LINKED, role: 'Admin' };
  assert.deepEqual(changesOf(promoted, { role: { from: 'Helper', to: 'Moderator' }, player: { from: 'uuid-1', to: PLAYER } }), { player: PLAYER });
  assert.deepEqual(changesOf(UNLINKED, { player: { from: 'uuid-1', to: PLAYER } }), {});
});

await test('a linked account without a known name shows its id', () => {
  assert.equal(assignedPlayerOf(UNLINKED), null);
  assert.deepEqual(assignedPlayerOf({ username: 'Lena', role: 'Helper', assignedMinecraftUuid: 'uuid-1' }), { uuid: 'uuid-1', username: 'uuid-1' });
});
