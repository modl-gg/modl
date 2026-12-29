import test from 'node:test';
import assert from 'node:assert/strict';

import { AUDIT_PAGE_PERMISSIONS, auditAccess, auditTabs, shownAuditTab } from './audit-access.ts';
import { PERMISSIONS } from '@/app/session/permissions.ts';

const analytics = PERMISSIONS.ADMIN_AUDIT_VIEW_ANALYTICS;
const logs = PERMISSIONS.ADMIN_AUDIT_VIEW_LOGS;

await test('the audit page opens for either child permission, never for the parent id alone', () => {
  assert.equal(AUDIT_PAGE_PERMISSIONS.includes(PERMISSIONS.ADMIN_AUDIT_VIEW), false);
  assert.equal(AUDIT_PAGE_PERMISSIONS.includes(PERMISSIONS.ADMIN_AUDIT_VIEW_DASHBOARD), false);
  assert.deepEqual(AUDIT_PAGE_PERMISSIONS, [analytics, logs]);
});

await test('audit access follows the analytics and logs permissions the backend routes check', () => {
  assert.deepEqual(auditAccess([analytics]), { analytics: true, logs: false });
  assert.deepEqual(auditAccess([logs]), { analytics: false, logs: true });
  assert.deepEqual(auditAccess([PERMISSIONS.ADMIN_AUDIT_VIEW, PERMISSIONS.ADMIN_AUDIT_VIEW_DASHBOARD]), { analytics: false, logs: false });
});

await test('analytics alone shows every analytics tab but neither the staff tab nor the log', () => {
  assert.deepEqual(auditTabs(auditAccess([analytics])), ['overview', 'tickets', 'punishments', 'players']);
});

await test('logs alone shows the punishment list, the staff tab, and the log', () => {
  assert.deepEqual(auditTabs(auditAccess([logs])), ['punishments', 'staff', 'log']);
});

await test('both permissions show every tab', () => {
  assert.deepEqual(auditTabs(auditAccess([analytics, logs])), ['overview', 'tickets', 'punishments', 'staff', 'players', 'log']);
});

await test('a tab the viewer cannot open falls back to the first allowed tab', () => {
  assert.equal(shownAuditTab('overview', auditAccess([logs])), 'punishments');
  assert.equal(shownAuditTab('staff', auditAccess([analytics])), 'overview');
  assert.equal(shownAuditTab('log', auditAccess([analytics])), 'overview');
  assert.equal(shownAuditTab('staff', auditAccess([analytics, logs])), 'staff');
});
