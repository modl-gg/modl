import test from 'node:test';
import assert from 'node:assert/strict';

import { SUPER_ADMIN_ROLE, buildRoleHierarchy, canRemoveUser, grantableRoles, hasHigherAuthority, type RoleDefinition } from './role-hierarchy.ts';

const hierarchy = buildRoleHierarchy([
  { name: SUPER_ADMIN_ROLE, order: 0 },
  { name: 'Admin', order: 1 },
  { name: 'Moderator', order: 2 },
  { name: 'Helper', order: 2 },
  { name: 'Trainee' },
]);

await test('a role without an order ranks below every ordered role', () => {
  assert.equal(hierarchy.get('Trainee')?.order, 999);
  assert.equal(hasHigherAuthority('Helper', 'Trainee', hierarchy), true);
});

await test('authority needs a strictly higher rank', () => {
  assert.equal(hasHigherAuthority('Admin', 'Moderator', hierarchy), true);
  assert.equal(hasHigherAuthority('Moderator', 'Admin', hierarchy), false);
  assert.equal(hasHigherAuthority('Moderator', 'Helper', hierarchy), false);
  assert.equal(hasHigherAuthority('Admin', 'Admin', hierarchy), false);
});

await test('an unknown role has no authority and is never outranked', () => {
  assert.equal(hasHigherAuthority('Ghost', 'Moderator', hierarchy), false);
  assert.equal(hasHigherAuthority('Admin', 'Ghost', hierarchy), false);
});

await test('a staff member can be removed only by a strictly higher role', () => {
  assert.equal(canRemoveUser('Admin', 'Moderator', hierarchy), true);
  assert.equal(canRemoveUser(SUPER_ADMIN_ROLE, 'Admin', hierarchy), true);
  assert.equal(canRemoveUser('Moderator', 'Helper', hierarchy), false);
  assert.equal(canRemoveUser('Moderator', 'Admin', hierarchy), false);
});

await test('the Super Admin can never be removed', () => {
  assert.equal(canRemoveUser(SUPER_ADMIN_ROLE, SUPER_ADMIN_ROLE, hierarchy), false);
  assert.equal(canRemoveUser('Admin', SUPER_ADMIN_ROLE, hierarchy), false);
});

await test('a role can be granted only by a strictly higher role, and the Super Admin role never', () => {
  const roles: RoleDefinition[] = [
    { name: SUPER_ADMIN_ROLE, order: 0 },
    { name: 'Admin', order: 1 },
    { name: 'Moderator', order: 2 },
    { name: 'Helper', order: 2 },
    { name: 'Trainee' },
  ];
  const names = (actorRole: string) => grantableRoles(actorRole, roles).map((role) => role.name);
  assert.deepEqual(names(SUPER_ADMIN_ROLE), ['Admin', 'Moderator', 'Helper', 'Trainee']);
  assert.deepEqual(names('Admin'), ['Moderator', 'Helper', 'Trainee']);
  assert.deepEqual(names('Moderator'), ['Trainee']);
  assert.deepEqual(names('Trainee'), []);
  assert.deepEqual(names('Ghost'), []);
});
