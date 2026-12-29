import test from 'node:test';
import assert from 'node:assert/strict';

import { ANTICHEAT_NAME_MAX_LENGTH, REPLAY_SETTING_RANGES } from './replay-setting-bounds.ts';

void test('the replay setting bounds are the ranges of the replay settings wire rules', () => {
  assert.deepEqual(REPLAY_SETTING_RANGES, {
    windowSeconds: { min: 10, max: 300 },
    radiusBlocks: { min: 16, max: 128 },
    memoryBudgetMb: { min: 16, max: 1024 },
  });
  assert.equal(ANTICHEAT_NAME_MAX_LENGTH, 32);
});
