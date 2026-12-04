import { apiErrorCode, isFeedbackShown } from '../../../../lib/http-error.ts';

const ERROR_KEYS: Readonly<Record<string, string>> = {
  IMPORT_NOT_AVAILABLE: 'pages.setup.import.errors.notAvailable',
  IMPORT_IN_PROGRESS: 'pages.setup.import.errors.inProgress',
  IMPORT_TOO_LARGE: 'pages.setup.import.reasons.archiveTooLarge',
  IMPORT_DISK_SPACE: 'pages.setup.import.reasons.diskSpace',
  IMPORT_LINK_NOT_ALLOWED: 'pages.setup.import.errors.linkNotAllowed',
  IMPORT_STAFF_SELECTION: 'pages.setup.import.errors.staffSelection',
  IMPORT_STORAGE_NOT_OWNED: 'pages.setup.import.errors.storageNotOwned',
  IMPORT_WRONG_STATE: 'pages.setup.import.errors.wrongState',
  IMPORT_UPLOAD_OFFSET: 'pages.setup.import.errors.uploadOffset',
  IMPORT_UPLOAD_INCOMPLETE: 'pages.setup.import.errors.uploadIncomplete',
  IMPORT_CHUNK_TOO_LARGE: 'pages.setup.import.errors.chunkTooLarge',
  IMPORT_NOT_FOUND: 'pages.setup.import.errors.notFound',
};

export const UNKNOWN_ERROR_KEY = 'pages.setup.import.errors.unknown';

export function importFailureKey(error: unknown): string | null {
  if (error === null || isFeedbackShown(error)) return null;
  const code = apiErrorCode(error);
  return code === null ? UNKNOWN_ERROR_KEY : ERROR_KEYS[code] ?? UNKNOWN_ERROR_KEY;
}
