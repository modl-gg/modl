import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';

import { repositoryFile } from '../../../test-support/repository-files.ts';
import { ApiHttpError } from './http-error.ts';
import { REFUSAL_KEYS, refusalText, TIMED_REFUSAL_KEYS } from './refusal-messages.ts';
import { z } from '@/lib/zod.ts';

const BACKEND = 'backend/src/main/java/gg/modl/backend';
const REFUSAL_SOURCES = [
  'appeal/service/AppealCodeService',
  'appeal/service/AppealRules',
  'appeal/service/WrongAppealCodeException',
  'database/failure/DatabaseUnavailableException',
  'player/service/StaffNoteRules',
  'punishment/service/EvidenceFileAttachments',
  'role/service/RoleErrors',
  'staff/service/InvitationRefusal',
  'storage/RecordUploadLimitExceededException',
  'storage/StaffUploadLimitExceededException',
  'storage/StorageLimitExceededException',
  'storage/TemporaryUploadLimitExceededException',
  'storage/VisitorStorageFullException',
  'storage/controller/PublicMediaController',
  'storage/service/EvidenceUploadAllowance',
  'storage/service/EvidenceUploadService',
  'storage/service/MediaAccessService',
  'storage/service/UploadOrchestrationService',
  'ticket/assignment/TicketAssigneeReplacement',
  'ticket/access/TicketEmailVerificationService',
  'ticket/content/TicketContentService',
  'ticket/content/TicketInputLimits',
  'ticket/service/AppealWorkflowTransitionService',
  'ticket/service/TicketService',
];

const englishLocale = z.record(z.string(), z.unknown()).parse(
  JSON.parse(readFileSync(new URL('../locales/en.json', import.meta.url), 'utf8'))
);
await i18next.init({
  lng: 'en',
  resources: { en: { translation: englishLocale } },
  interpolation: { escapeValue: false },
});
const { t } = i18next;

const refused = (code: string, message: string, retryAfterSeconds: number | null = null) =>
  new ApiHttpError(409, 'Conflict', JSON.stringify({ code, message }), retryAfterSeconds);

await test('every refusal has a text, and only the timed ones ask for the time', () => {
  for (const key of REFUSAL_KEYS.values()) {
    assert.ok(i18next.exists(key), key);
    assert.equal(t(key).includes('{{'), false, key);
  }
  for (const key of TIMED_REFUSAL_KEYS.values()) {
    assert.ok(i18next.exists(key), key);
    assert.ok(t(key, { time: '9 days' }).includes('9 days'), key);
  }
});

await test('every code is one the server sends', () => {
  const sources = REFUSAL_SOURCES.map((source) => readFileSync(repositoryFile(`${BACKEND}/${source}.java`), 'utf8')).join('\n');
  for (const code of [...REFUSAL_KEYS.keys(), ...TIMED_REFUSAL_KEYS.keys()]) {
    assert.ok(sources.includes(`"${code}"`), code);
  }
});

await test('a known refusal reads in the language of the panel, not in the words of the server', () => {
  assert.equal(refusalText(refused('EVIDENCE_TOKEN_INVALID', 'server words'), t, 'fallback'), t('evidence.invalidToken'));
});

await test('a timed refusal names the wait, or a moment when the server names none', () => {
  assert.equal(refusalText(refused('VERIFICATION_COOLDOWN', 'server words', 30), t, 'fallback'), t('refusals.verificationCooldown', { time: '30 seconds' }));
  assert.equal(refusalText(refused('VERIFICATION_COOLDOWN', 'server words'), t, 'fallback'), t('toast.rateLimitExceededDesc'));
});

await test('any other error keeps its own text or the fallback', () => {
  assert.equal(refusalText(refused('UPLOAD_INVALID', 'Files may have at most 10 MB'), t, 'fallback'), 'Files may have at most 10 MB');
  assert.equal(refusalText(new ApiHttpError(500, 'Server Error', ''), t, 'fallback'), 'fallback');
  assert.equal(refusalText(null, t, 'fallback'), 'fallback');
});
