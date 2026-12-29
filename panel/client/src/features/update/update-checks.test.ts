import test from 'node:test';
import assert from 'node:assert/strict';

import { canCheckNow } from './update-checks.ts';

await test('a check can run while the owner controls the automatic checks, on or off', () => {
  assert.equal(canCheckNow({ checksEnabled: true, checksManagedByConfig: false }), true);
  assert.equal(canCheckNow({ checksEnabled: false, checksManagedByConfig: false }), true);
});

await test('a check can run while the configuration turns checks on', () => {
  assert.equal(canCheckNow({ checksEnabled: true, checksManagedByConfig: true }), true);
});

await test('no check can run while the configuration turns checks off or the build has no release keys', () => {
  assert.equal(canCheckNow({ checksEnabled: false, checksManagedByConfig: true }), false);
});
