import test from 'node:test';
import assert from 'node:assert/strict';

import { authenticatorOperation, passwordOperation, proofKindFor, type ProofFactors } from './reauthentication.ts';

const BOTH: ProofFactors = { totpEnabled: true, hasPassword: true, emailChangeProof: 'code' };
const AUTHENTICATOR_ONLY: ProofFactors = { totpEnabled: true, hasPassword: false, emailChangeProof: 'code' };
const PASSWORD_ONLY: ProofFactors = { totpEnabled: false, hasPassword: true, emailChangeProof: 'password' };
const NEITHER: ProofFactors = { totpEnabled: false, hasPassword: false, emailChangeProof: 'email-code' };

await test('changing an existing password asks for the current password', () => {
  assert.equal(passwordOperation(BOTH), 'change-password');
  assert.equal(proofKindFor(passwordOperation(BOTH), BOTH), 'password');
  assert.equal(proofKindFor(passwordOperation(PASSWORD_ONLY), PASSWORD_ONLY), 'password');
});

await test('setting a first password is a new credential, proven by the authenticator when there is one', () => {
  assert.equal(passwordOperation(AUTHENTICATOR_ONLY), 'add-credential');
  assert.equal(proofKindFor(passwordOperation(AUTHENTICATOR_ONLY), AUTHENTICATOR_ONLY), 'code');
});

await test('a new credential is proven the way the server chose for the account, a code to the current address becoming a confirmation code', () => {
  assert.equal(proofKindFor('add-credential', BOTH), 'code');
  assert.equal(proofKindFor('add-credential', AUTHENTICATOR_ONLY), 'code');
  assert.equal(proofKindFor('add-credential', PASSWORD_ONLY), 'password');
  assert.equal(proofKindFor('add-credential', NEITHER), 'confirmation-code');
});

await test('removing a passkey is proven the same way as adding a credential', () => {
  for (const factors of [BOTH, AUTHENTICATOR_ONLY, PASSWORD_ONLY, NEITHER]) {
    assert.equal(proofKindFor('remove-credential', factors), proofKindFor('add-credential', factors));
  }
});

await test('managing an enabled authenticator needs its code, enabling the first one is a new credential', () => {
  assert.equal(authenticatorOperation(BOTH), 'manage-totp');
  assert.equal(proofKindFor('manage-totp', BOTH), 'code');
  assert.equal(authenticatorOperation(PASSWORD_ONLY), 'add-credential');
  assert.equal(proofKindFor(authenticatorOperation(PASSWORD_ONLY), PASSWORD_ONLY), 'password');
});
