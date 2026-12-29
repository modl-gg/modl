import test from 'node:test';
import assert from 'node:assert/strict';
import type { OperatorLimitId, OperatorLimitSetting } from '@/features/settings/system/operations';
import { changedLimitValues, limitDraftsOf } from './operator-limit-drafts.ts';

function limit(id: OperatorLimitId, overrides: Partial<OperatorLimitSetting> = {}): OperatorLimitSetting {
  return { id, value: 100, min: 1, max: 10_240, defaultValue: 100, managed: false, environmentVariable: 'MODL_LIMIT', ...overrides };
}

const LIMITS = [
  limit('maxUploadMb'),
  limit('maxStorageGb', { value: 0, min: 0 }),
  limit('backupKeep', { value: 7, max: 365, managed: true }),
];

await test('drafts hold the text of every limit that can be edited here', () => {
  assert.deepEqual(limitDraftsOf(LIMITS), { maxUploadMb: '100', maxStorageGb: '0' });
});

await test('unchanged drafts change nothing, also when a limit has no draft yet', () => {
  assert.deepEqual(changedLimitValues(limitDraftsOf(LIMITS), LIMITS), {});
  assert.deepEqual(changedLimitValues({}, LIMITS), {});
});

await test('only the changed limits are sent', () => {
  assert.deepEqual(changedLimitValues({ maxUploadMb: ' 250 ', maxStorageGb: '0' }, LIMITS), { maxUploadMb: 250 });
});

await test('a limit set by the configuration is skipped, whatever its draft says', () => {
  assert.deepEqual(changedLimitValues({ backupKeep: 'many' }, LIMITS), {});
});

await test('one invalid number refuses the whole change', () => {
  for (const text of ['', '0', '10241', '1.5', '-5', '1e3']) {
    assert.equal(changedLimitValues({ maxUploadMb: text, maxStorageGb: '5' }, LIMITS), null, text);
  }
});
