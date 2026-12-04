import test from 'node:test';
import assert from 'node:assert/strict';

import { authFailureKey, authFailureOf, minutesUntilRetry } from './auth-errors.ts';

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

await test('a passkey ceremony refused for the Panel URL explains where passkeys work', () => {
  assert.equal(authFailureKey('PASSKEY_ADDRESS_UNSUPPORTED', 'toast.passkeyStartFailed'), 'pages.secondFactor.passkeyNeedsPanelDomain');
});
