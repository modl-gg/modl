import i18next, { type TFunction } from 'i18next';
import { apiErrorCode, ApiHttpError, describeError } from './http-error.ts';
import { waitTimeText } from './wait-time.ts';

export const REFUSAL_KEYS: ReadonlyMap<string, string> = new Map([
  ['VERIFICATION_CODE_INVALID', 'auth.invalidCode'],
  ['UPLOAD_ACCESS_DENIED', 'refusals.uploadNotAllowed'],
  ['UPLOAD_TYPE_NOT_ALLOWED', 'refusals.uploadNotAllowed'],
  ['UPLOAD_KEY_MISMATCH', 'refusals.uploadNotAllowed'],
  ['UPLOAD_RECORD_NOT_FOUND', 'refusals.recordNotFound'],
  ['UPLOAD_NOT_FOUND', 'refusals.uploadMissing'],
  ['EVIDENCE_UPLOAD_MISSING', 'refusals.uploadMissing'],
  ['UPLOAD_TEMPORARY_LIMIT', 'refusals.temporaryUploadLimit'],
  ['UPLOAD_RECORD_LIMIT', 'refusals.recordUploadLimit'],
  ['UPLOAD_STAFF_LIMIT', 'refusals.staffUploadLimit'],
  ['ATTACHMENT_NOT_UPLOADED', 'refusals.uploadNotAllowed'],
  ['STORAGE_FULL', 'refusals.storageFull'],
  ['UPLOAD_VISITOR_STORAGE_FULL', 'refusals.visitorStorageFull'],
  ['EVIDENCE_TOKEN_INVALID', 'evidence.invalidToken'],
  ['EVIDENCE_UPLOAD_LIMIT', 'refusals.evidenceLimit'],
  ['EVIDENCE_URL_INVALID', 'evidence.submitFailed'],
  ['TICKET_ALREADY_SUBMITTED', 'refusals.alreadySubmitted'],
  ['TICKET_ASSIGNEE_NOT_STAFF', 'refusals.assigneeNotStaff'],
  ['TICKET_REPLY_ALREADY_SENT', 'refusals.replyAlreadySent'],
  ['TICKET_THREAD_FULL', 'publicReply.threadFull'],
  ['TICKET_STAFF_TEXT_FULL', 'refusals.staffTextFull'],
  ['APPEAL_CODE_WRONG', 'appeals.code.wrong'],
  ['APPEAL_LIMIT_REACHED', 'appeals.alreadyAppealed'],
  ['APPEAL_IN_PROGRESS', 'appeals.alreadyAppealed'],
  ['STAFF_NOTE_LIMIT_REACHED', 'refusals.staffNoteLimit'],
  ['DATABASE_MOVING', 'refusals.databaseMoving'],
  ['STAFF_INVITE_EMAIL_INVALID', 'auth.invalidEmail'],
  ['STAFF_INVITE_OWNER_EMAIL', 'refusals.inviteOwner'],
  ['STAFF_INVITE_ALREADY_STAFF', 'refusals.inviteAlreadyStaff'],
  ['STAFF_INVITE_PENDING', 'refusals.invitePending'],
  ['STAFF_INVITE_NONE_SENT', 'refusals.inviteNoneSent'],
]);

export const TIMED_REFUSAL_KEYS: ReadonlyMap<string, string> = new Map([
  ['VERIFICATION_COOLDOWN', 'refusals.verificationCooldown'],
  ['VERIFICATION_LOCKED', 'refusals.verificationLocked'],
  ['APPEAL_CODE_LOCKED', 'refusals.verificationLocked'],
]);

const UNKNOWN_WAIT_KEY = 'toast.rateLimitExceededDesc';

export function refusalText(error: unknown, t: TFunction, fallback: string): string {
  const code = apiErrorCode(error) ?? '';
  const timedKey = TIMED_REFUSAL_KEYS.get(code);
  if (timedKey !== undefined) {
    const seconds = error instanceof ApiHttpError ? error.retryAfterSeconds : null;
    return seconds === null ? t(UNKNOWN_WAIT_KEY) : t(timedKey, { time: waitTimeText(seconds, i18next.language) });
  }
  const key = REFUSAL_KEYS.get(code);
  return key === undefined ? describeError(error, fallback) : t(key);
}
