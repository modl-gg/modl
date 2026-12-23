import test from 'node:test';
import assert from 'node:assert/strict';

import { routeBranch } from './route-branch.ts';

await test('the root redirects to the panel only while the homepage is off', () => {
  assert.deepEqual(routeBranch('/', false), { kind: 'redirect', to: '/panel' });
  assert.deepEqual(routeBranch('/', true), { kind: 'public' });
});

await test('standalone and shared replay pages are routed before the homepage redirect', () => {
  for (const enabled of [true, false]) {
    assert.deepEqual(routeBranch('/replay/token', enabled), { kind: 'shared-replay' });
    for (const location of ['/auth', '/panel/auth', '/appeal', '/ticket/abc', '/submit-ticket', '/setup', '/voice/token']) {
      assert.deepEqual(routeBranch(location, enabled), { kind: 'standalone' }, location);
    }
  }
});

await test('public pages stay public and panel pages reach the panel while the homepage is off', () => {
  for (const location of ['/knowledgebase', '/article/rules', '/privacy/moderation', '/missing']) {
    assert.deepEqual(routeBranch(location, false), { kind: 'public' }, location);
  }
  for (const location of ['/panel', '/panel/tickets', '/panel/settings/homepage']) {
    assert.deepEqual(routeBranch(location, false), { kind: 'panel' }, location);
  }
});
