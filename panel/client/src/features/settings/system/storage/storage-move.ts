import type { StorageBackendId, StorageSettings, StorageTransfer } from '@/features/settings/system/operations';

export const MAX_OLD_COPIES = 4;

export type StorageMoveState = Pick<StorageSettings, 'active' | 'transfer' | 'oldCopies' | 'removingOldCopies' | 's3Configured'>;

export interface StorageMove {
  target: StorageBackendId;
  movingBack: boolean;
  allowed: boolean;
}

export function unfinishedTransfer(transfer: StorageTransfer | null): StorageTransfer | null {
  return transfer !== null && transfer.state !== 'done' ? transfer : null;
}

export function storageMove(settings: StorageMoveState, s3Unsaved: boolean): StorageMove {
  const unfinished = unfinishedTransfer(settings.transfer);
  const movingBack = unfinished !== null;
  const target: StorageBackendId = unfinished === null ? otherBackend(settings.active) : unfinished.source;
  const s3Ready = target !== 's3' || (settings.s3Configured && !s3Unsaved);
  const roomForOldCopy = movingBack || settings.oldCopies.length < MAX_OLD_COPIES;
  return { target, movingBack, allowed: s3Ready && roomForOldCopy && !settings.removingOldCopies };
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
