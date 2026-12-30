import test from 'node:test';
import assert from 'node:assert/strict';
import type { StorageTransfer } from '@/features/settings/system/operations';
import { MAX_OLD_COPIES, oldCopyPlaces, storageMove, type StorageMoveState } from './storage-move.ts';

const SETTLED: StorageMoveState = {
  active: 's3',
  transfer: null,
  oldCopies: [],
  removingOldCopies: false,
  s3Configured: true,
};

function transfer(state: StorageTransfer['state']): StorageTransfer {
  return {
    state,
    source: 'local',
    target: 's3',
    copiedObjects: 0,
    copiedBytes: 0,
    skippedObjects: 0,
    failedObjects: 0,
    lastError: '',
    startedAt: null,
    updatedAt: null,
    finishedAt: null,
  };
}

await test('a settled storage moves to the other backend', () => {
  assert.deepEqual(storageMove(SETTLED, false), { target: 'local', movingBack: false, blocker: null });
  assert.deepEqual(storageMove({ ...SETTLED, active: 'local' }, false), { target: 's3', movingBack: false, blocker: null });
});

await test('a full set of old copies blocks a new move but not a move back', () => {
  const full: StorageMoveState = { ...SETTLED, oldCopies: ['local', 's3', 's3', 's3'] };
  assert.equal(full.oldCopies.length, MAX_OLD_COPIES);
  assert.equal(storageMove(full, false).blocker, 'oldCopies');
  assert.equal(storageMove({ ...full, oldCopies: full.oldCopies.slice(1) }, false).blocker, null);
  assert.deepEqual(storageMove({ ...full, transfer: transfer('running') }, false), { target: 'local', movingBack: true, blocker: null });
  assert.deepEqual(storageMove({ ...full, transfer: transfer('failed') }, false), { target: 'local', movingBack: true, blocker: null });
  assert.equal(storageMove({ ...full, transfer: transfer('done') }, false).blocker, 'oldCopies');
});

await test('removing old copies blocks every move', () => {
  assert.equal(storageMove({ ...SETTLED, removingOldCopies: true }, false).blocker, 'removingOldCopies');
});

await test('a move to S3 needs a saved, complete connection', () => {
  const local: StorageMoveState = { ...SETTLED, active: 'local' };
  assert.equal(storageMove(local, true).blocker, 'savedS3');
  assert.equal(storageMove({ ...local, s3Configured: false }, false).blocker, 's3');
  assert.equal(storageMove(SETTLED, true).blocker, null);
});

await test('old copies are on one kind of storage, on both, or nowhere', () => {
  assert.equal(oldCopyPlaces(['local']), 'local');
  assert.equal(oldCopyPlaces(['s3', 's3']), 's3');
  assert.equal(oldCopyPlaces(['local', 's3', 's3', 's3']), 'both');
  assert.equal(oldCopyPlaces(['s3', 'local', 's3']), 'both');
  assert.equal(oldCopyPlaces([]), null);
});
