import type { TFunction } from 'i18next';
import { apiErrorCode, describeError } from '@/lib/http-error';

const BLOCKED_KEYS: Readonly<Record<string, string>> = {
  STORAGE_UPDATE_INSTALLING: 'settings.storage.blocked.updateInstalling',
  STORAGE_DATABASE_MOVING: 'settings.storage.blocked.databaseMoving',
  STORAGE_IMPORT_RUNNING: 'settings.storage.blocked.importRunning',
};

export function storageErrorText(error: unknown, t: TFunction, fallback: string): string {
  const code = apiErrorCode(error);
  const key = code === null ? undefined : BLOCKED_KEYS[code];
  return key === undefined ? describeError(error, fallback) : t(key);
}
