import assert from 'node:assert/strict';
import test from 'node:test';
import { invitationFormRefusalOf } from './invitation-refusal.ts';

await test('a taken display name is a refusal of the form, not of the invitation', () => {
  assert.equal(invitationFormRefusalOf('STAFF_USERNAME_TAKEN'), 'display-name');
  assert.equal(invitationFormRefusalOf('STAFF_USERNAME_RESERVED'), 'display-name');
  assert.equal(invitationFormRefusalOf('STAFF_USERNAME_INVALID'), 'display-name');
});

await test('a password problem keeps the form open', () => {
  assert.equal(invitationFormRefusalOf('PASSWORD_REQUIRED'), 'password-missing');
  assert.equal(invitationFormRefusalOf('PASSWORD_POLICY'), 'credentials');
  assert.equal(invitationFormRefusalOf('SIGN_IN_METHOD_DISABLED'), 'credentials');
});

await test('a refused invitation is not a problem of the form', () => {
  assert.equal(invitationFormRefusalOf('NOT_FOUND'), null);
  assert.equal(invitationFormRefusalOf('CONFLICT'), null);
  assert.equal(invitationFormRefusalOf(null), null);
});
