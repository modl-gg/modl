import test from 'node:test';
import assert from 'node:assert/strict';

import { ApiHttpError } from '@/lib/http-error';
import { nullWithoutAccess, requiredSettingsData, settingsVersion } from './settings-envelope.ts';

await test('settings without data are a failure, not an empty document', () => {
  assert.throws(() => requiredSettingsData({}), /carries no data/);
  assert.equal(requiredSettingsData({ data: 'stored' }), 'stored');
});

await test('a section the viewer may not read is empty, and every other failure is reported', async () => {
  assert.equal(await nullWithoutAccess(async () => Promise.reject(new ApiHttpError(403, 'Forbidden', ''))), null);
  assert.equal(await nullWithoutAccess(async () => Promise.reject(new ApiHttpError(401, 'Unauthorized', ''))), null);
  await assert.rejects(nullWithoutAccess(async () => Promise.reject(new ApiHttpError(500, 'Internal Server Error', ''))), /500/);
});

await test('a settings response without a version counts as version zero', () => {
  assert.equal(settingsVersion(undefined), 0);
});
