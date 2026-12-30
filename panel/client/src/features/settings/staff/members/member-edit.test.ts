import assert from 'node:assert/strict';
import test from 'node:test';
import { assignedPlayerOf, changesOf, hasChanges } from './member-edit.ts';

const LINKED = { role: 'Helper', assignedMinecraftUuid: 'uuid-1', assignedMinecraftUsername: 'lenaa_' };
const UNLINKED = { role: 'Helper' };
const PLAYER = { uuid: 'uuid-2', username: 'ivoski' };

await test('only what differs from the saved member is sent', () => {
  assert.deepEqual(
    changesOf(LINKED, { role: { from: 'Helper', to: 'Moderator' }, player: { from: 'uuid-1', to: { uuid: 'uuid-1', username: 'lenaa_' } } }),
    { role: 'Moderator' },
  );
  assert.deepEqual(changesOf(LINKED, { role: { from: 'Helper', to: 'Helper' }, player: { from: 'uuid-1', to: PLAYER } }), { player: PLAYER });
  assert.deepEqual(changesOf(LINKED, { player: { from: 'uuid-1', to: null } }), { player: null });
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
  assert.deepEqual(assignedPlayerOf({ role: 'Helper', assignedMinecraftUuid: 'uuid-1' }), { uuid: 'uuid-1', username: 'uuid-1' });
});
