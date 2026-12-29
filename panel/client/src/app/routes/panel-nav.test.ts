import test from 'node:test';
import assert from 'node:assert/strict';

import { panelNavEntries, type PanelNavId } from './panel-nav.ts';
import { PERMISSIONS } from '../session/permissions.ts';

function navIds(granted: readonly string[]): readonly PanelNavId[] {
  return panelNavEntries(granted).map((entry) => entry.id);
}

await test('a role without permissions sees only home and settings', () => {
  assert.deepEqual(navIds([]), ['home', 'settings']);
});

await test('tickets need the ticket view permission, not the reply or close permissions', () => {
  assert.deepEqual(navIds([PERMISSIONS.TICKET_REPLY_ALL, PERMISSIONS.TICKET_CLOSE_ALL, PERMISSIONS.TICKET_MANAGE]), ['home', 'settings']);
  assert.deepEqual(navIds([PERMISSIONS.TICKET_VIEW_ALL]), ['home', 'tickets', 'settings']);
});

await test('lookup follows the player view rule', () => {
  for (const granted of [PERMISSIONS.PUNISHMENT_VIEW, PERMISSIONS.PUNISHMENT_MODIFY, 'punishment.apply.4']) {
    assert.deepEqual(navIds([granted]), ['home', 'lookup', 'settings'], granted);
  }
  assert.deepEqual(navIds([PERMISSIONS.PLAYER_NOTE, PERMISSIONS.PUNISHMENT_MODIFY_PARDON]), ['home', 'settings']);
});

await test('audit opens for either audit child permission', () => {
  assert.deepEqual(navIds([PERMISSIONS.ADMIN_AUDIT_VIEW_ANALYTICS]), ['home', 'audit', 'settings']);
  assert.deepEqual(navIds([PERMISSIONS.ADMIN_AUDIT_VIEW_LOGS]), ['home', 'audit', 'settings']);
  assert.deepEqual(navIds([PERMISSIONS.ADMIN_AUDIT_VIEW_DASHBOARD]), ['home', 'settings']);
});

await test('every entry keeps its order and path', () => {
  const all = panelNavEntries([
    PERMISSIONS.PUNISHMENT_VIEW,
    PERMISSIONS.TICKET_VIEW_ALL,
    PERMISSIONS.ADMIN_AUDIT_VIEW_LOGS,
  ]);
  assert.deepEqual(all.map((entry) => entry.path), ['/panel', '/panel/lookup', '/panel/tickets', '/panel/audit', '/panel/settings']);
});
