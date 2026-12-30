import type { StorageBackendId, StorageSettings, StorageTransfer } from '@/features/settings/system/operations';

export const MAX_OLD_COPIES = 4;

export type StorageMoveState = Pick<StorageSettings, 'active' | 'transfer' | 'oldCopies' | 'removingOldCopies' | 's3Configured'>;

export type StorageMoveBlocker = 's3' | 'savedS3' | 'oldCopies' | 'removingOldCopies';

export interface StorageMove {
  target: StorageBackendId;
  movingBack: boolean;
  blocker: StorageMoveBlocker | null;
}

export function unfinishedTransfer(transfer: StorageTransfer | null): StorageTransfer | null {
  return transfer !== null && transfer.state !== 'done' ? transfer : null;
}

export function storageMove(settings: StorageMoveState, s3Unsaved: boolean): StorageMove {
  const unfinished = unfinishedTransfer(settings.transfer);
  const movingBack = unfinished !== null;
  const target: StorageBackendId = unfinished === null ? otherBackend(settings.active) : unfinished.source;
  return { target, movingBack, blocker: moveBlocker(settings, target, movingBack, s3Unsaved) };
}

function moveBlocker(settings: StorageMoveState, target: StorageBackendId, movingBack: boolean, s3Unsaved: boolean): StorageMoveBlocker | null {
  if (settings.removingOldCopies) return 'removingOldCopies';
  if (target === 's3' && s3Unsaved) return 'savedS3';
  if (target === 's3' && !settings.s3Configured) return 's3';
  return !movingBack && settings.oldCopies.length >= MAX_OLD_COPIES ? 'oldCopies' : null;
}

export type OldCopyPlaces = StorageBackendId | 'both';

export function oldCopyPlaces(oldCopies: readonly StorageBackendId[]): OldCopyPlaces | null {
  const [first] = oldCopies;
  if (first === undefined) return null;
  return oldCopies.every((backend) => backend === first) ? first : 'both';
}

function otherBackend(backend: StorageBackendId): StorageBackendId {
  return backend === 's3' ? 'local' : 's3';
}
