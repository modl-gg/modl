import test from 'node:test';
import assert from 'node:assert/strict';

import { appealLimitDraft, appealsPerPunishment } from './appeals-per-punishment.ts';

await test('unlimited is stored as zero and comes back as unlimited', () => {
  assert.equal(appealsPerPunishment({ unlimited: true, limit: '' }), 0);
  assert.deepEqual(appealLimitDraft(0), { unlimited: true, limit: '1' });
});

await test('a typed limit is a whole number from one to the most the server takes', () => {
  assert.deepEqual(appealLimitDraft(3), { unlimited: false, limit: '3' });
  assert.equal(appealsPerPunishment({ unlimited: false, limit: '3' }), 3);
  assert.equal(appealsPerPunishment({ unlimited: false, limit: '100' }), 100);
  for (const limit of ['', '0', '-1', '1.5', '101', 'many']) {
    assert.equal(appealsPerPunishment({ unlimited: false, limit }), null, limit);
  }
});
