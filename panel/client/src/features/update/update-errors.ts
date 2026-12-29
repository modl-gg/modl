import { apiErrorCode } from '@/api/http-error';

const ERROR_KEYS: Record<string, string> = {
  UPDATE_CHECK_DISABLED: 'updates.error.checkDisabled',
  UPDATE_VERSION_STALE: 'updates.error.stale',
  UPDATE_NOT_INSTALLABLE: 'updates.error.notInstallable',
  UPDATE_IN_PROGRESS: 'updates.error.inProgress',
  UPDATE_ROLLOUT_NOT_RUNNING: 'updates.error.rolloutEnded',
  UPDATE_PANEL_NOT_READY: 'updates.error.panelNotReady',
  UPDATE_DATABASE_MOVING: 'updates.error.databaseMoving',
  UPDATE_IMPORT_RUNNING: 'updates.error.importRunning',
  UPDATE_STORAGE_MOVING: 'updates.error.storageMoving',
  UPDATE_STATE_DAMAGED: 'updates.error.stateDamaged',
};

export function updateErrorKey(error: unknown): string {
  const code = apiErrorCode(error);
  return (code === null ? undefined : ERROR_KEYS[code]) ?? 'updates.error.generic';
}
