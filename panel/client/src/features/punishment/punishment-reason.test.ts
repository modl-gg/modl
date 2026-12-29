import test from 'node:test';
import assert from 'node:assert/strict';

import { punishmentReason } from './punishment-reason.ts';

await test('the reason of a punishment is shown trimmed, whatever its type is', () => {
  assert.equal(punishmentReason({ reason: ' fly hack ' }), 'fly hack');
});

await test('a missing or blank reason is no reason', () => {
  assert.equal(punishmentReason({}), null);
  assert.equal(punishmentReason({ reason: undefined }), null);
  assert.equal(punishmentReason({ reason: '  ' }), null);
});
