import test from 'node:test';
import assert from 'node:assert/strict';

import { isSettingsQueryKey } from './settings-queries.ts';

await test('every settings area is refreshed by a settings invalidation', () => {
  for (const root of [
    '/v1/public/settings',
    '/v1/panel/settings/general',
    '/v1/panel/settings/webhooks',
    '/v1/panel/settings/storage',
    '/v1/panel/settings/limits',
    '/v1/panel/settings/sign-in',
    '/v1/panel/settings/player-addresses',
    '/v1/panel/settings/ticket-labels',
    '/v1/panel/settings/appeals',
    '/v1/panel/settings/staff-notes',
    '/v1/panel/updates',
    '/v1/panel/media/config',
    '/v1/public/media/config',
  ]) {
    assert.equal(isSettingsQueryKey([root]), true, root);
  }
  assert.equal(isSettingsQueryKey(['/v1/panel/settings/ticket-labels', 'labels']), true);
});

await test('other panel data is left alone', () => {
  for (const key of [['/v1/settings'], ['/v1/panel/players'], ['/v1/panel/settingsx'], ['userPermissions'], [42], []]) {
    assert.equal(isSettingsQueryKey(key), false, JSON.stringify(key));
  }
});
