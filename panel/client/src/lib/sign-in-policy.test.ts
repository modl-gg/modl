import test from 'node:test';
import assert from 'node:assert/strict';

import { ownerPasswordMissingFor } from './sign-in-policy.ts';

await test('password sign-in needs an owner password', () => {
  assert.equal(ownerPasswordMissingFor('password', false), true);
  assert.equal(ownerPasswordMissingFor('password', true), false);
});

await test('email code sign-in needs no owner password', () => {
  assert.equal(ownerPasswordMissingFor('email-code', false), false);
  assert.equal(ownerPasswordMissingFor('email-code', true), false);
});
