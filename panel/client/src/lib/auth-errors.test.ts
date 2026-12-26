import test from 'node:test';
import assert from 'node:assert/strict';

import {
  authFailureKey,
  authFailureOf,
  loginLinkFailureOf,
  minutesUntilRetry,
  profileRejectionKey,
  staffTwoFactorLinkFailureOf,
} from './auth-errors.ts';

await test('a retry wait is whole minutes, at least one, and one minute when unknown', () => {
  assert.equal(minutesUntilRetry(null), 1);
  assert.equal(minutesUntilRetry(0), 1);
  assert.equal(minutesUntilRetry(61), 2);
  assert.equal(minutesUntilRetry(600), 10);
});

await test('an unmapped code keeps the localized fallback instead of server text', () => {
  assert.equal(authFailureKey(null, 'toast.sendCodeFailed'), 'toast.sendCodeFailed');
  assert.equal(authFailureKey('TOO_MANY_ATTEMPTS', 'toast.passkeyFailed'), 'auth.tooManyAttempts');
});

await test('machine codes choose the message, never the message text', () => {
  assert.equal(authFailureOf('INVALID_CREDENTIALS'), 'invalid-credentials');
  assert.equal(authFailureOf('PASSWORD_HASHING_BUSY'), 'busy');
  assert.equal(authFailureOf(null), null);
  assert.equal(authFailureKey('SOMETHING_ELSE', 'toast.error'), 'toast.error');
});

await test('a wrong email code and a lockout are told apart', () => {
  assert.equal(authFailureOf('LOGIN_CODE_INVALID'), 'code-invalid');
  assert.equal(authFailureOf('TOO_MANY_ATTEMPTS'), 'too-many-attempts');
  assert.equal(authFailureKey('TOO_MANY_ATTEMPTS', 'toast.loginErrorDesc'), 'auth.tooManyAttempts');
});

await test('a passkey ceremony refused for the Panel URL explains where passkeys work', () => {
  assert.equal(authFailureKey('PASSKEY_ADDRESS_UNSUPPORTED', 'toast.passkeyStartFailed'), 'pages.secondFactor.passkeyNeedsPanelDomain');
});

await test('passkey refusals explain an unknown passkey and an account without access', () => {
  assert.equal(authFailureKey('PASSKEY_NOT_RECOGNIZED', 'toast.passkeyFailed'), 'auth.passkeyNotRecognized');
  assert.equal(authFailureKey('PASSKEY_ACCOUNT_NOT_AUTHORIZED', 'toast.passkeyFailed'), 'auth.passkeyAccountNotAuthorized');
  assert.equal(authFailureKey('PASSKEY_CEREMONY_EXPIRED', 'toast.passkeyFailed'), 'auth.passkeyExpired');
  assert.equal(authFailureKey('PASSKEY_OTHER_ACCOUNT', 'toast.passkeyFailed'), 'auth.passkeyOtherAccount');
  assert.equal(authFailureKey('PASSKEY_VERIFICATION_FAILED', 'toast.passkeyFailed'), 'toast.passkeyFailed');
  assert.equal(authFailureKey('PASSKEY_REGISTRATION_FAILED', 'toast.error'), 'settings.passkey.registerFailed');
});

await test('a rejected login link reads as expired', () => {
  assert.equal(loginLinkFailureOf('LOGIN_LINK_INVALID'), 'expired');
  assert.equal(loginLinkFailureOf('INVALID_ARGUMENT'), 'expired');
  assert.equal(loginLinkFailureOf('NOT_FOUND'), 'expired');
});

await test('a rate limited login link can be retried later', () => {
  assert.equal(loginLinkFailureOf('RATE_LIMITED'), 'rate-limited');
  assert.equal(loginLinkFailureOf('TOO_MANY_ATTEMPTS'), 'rate-limited');
});

await test('any other login link failure is shown as unavailable', () => {
  assert.equal(loginLinkFailureOf(null), 'unavailable');
  assert.equal(loginLinkFailureOf('UNAUTHENTICATED'), 'unavailable');
  assert.equal(loginLinkFailureOf('DATABASE_MOVING'), 'unavailable');
});

await test('a rejected staff verification link reads as invalid', () => {
  assert.equal(staffTwoFactorLinkFailureOf('TWO_FACTOR_LINK_INVALID'), 'invalid');
  assert.equal(staffTwoFactorLinkFailureOf('INVALID_ARGUMENT'), 'invalid');
  assert.equal(staffTwoFactorLinkFailureOf('NOT_FOUND'), 'invalid');
});

await test('any other staff verification failure can be retried', () => {
  assert.equal(staffTwoFactorLinkFailureOf(null), 'failed');
  assert.equal(staffTwoFactorLinkFailureOf('RATE_LIMITED'), 'failed');
  assert.equal(staffTwoFactorLinkFailureOf('UNAUTHENTICATED'), 'failed');
});

await test('a refused profile change names the field that was refused', () => {
  assert.equal(profileRejectionKey('STAFF_USERNAME_INVALID'), 'settings.profileRejected.displayNameInvalid');
  assert.equal(profileRejectionKey('STAFF_USERNAME_TAKEN'), 'settings.profileRejected.displayNameTaken');
  assert.equal(profileRejectionKey('STAFF_USERNAME_RESERVED'), 'settings.profileRejected.displayNameReserved');
  assert.equal(profileRejectionKey('PROFILE_LANGUAGE_UNSUPPORTED'), 'settings.profileRejected.languageUnsupported');
  assert.equal(profileRejectionKey('PROFILE_DATE_FORMAT_UNSUPPORTED'), 'settings.profileRejected.dateFormatUnsupported');
});

await test('any other profile failure keeps the shared save failure message', () => {
  assert.equal(profileRejectionKey('CONFLICT'), null);
  assert.equal(profileRejectionKey(null), null);
});
