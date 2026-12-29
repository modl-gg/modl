import test from 'node:test';
import assert from 'node:assert/strict';

import { ApiHttpError } from '@/api/http-error.ts';
import { canDeleteRole, isRoleInUseError, ROLE_IN_USE_CODE } from './role-delete.ts';

await test('a role can be deleted only while no staff member holds it', () => {
  assert.equal(canDeleteRole({ userCount: 0 }), true);
  assert.equal(canDeleteRole({ userCount: 1 }), false);
  assert.equal(canDeleteRole({ userCount: 12 }), false);
});

await test('a refusal because the role is in use is recognized by its code', () => {
  const inUse = new ApiHttpError(409, 'Conflict', JSON.stringify({ code: ROLE_IN_USE_CODE, message: 'in use' }));
  const otherConflict = new ApiHttpError(409, 'Conflict', JSON.stringify({ code: 'CONFLICT', message: 'in use' }));

  assert.equal(isRoleInUseError(inUse), true);
  assert.equal(isRoleInUseError(otherConflict), false);
  assert.equal(isRoleInUseError(new Error('in use')), false);
});
