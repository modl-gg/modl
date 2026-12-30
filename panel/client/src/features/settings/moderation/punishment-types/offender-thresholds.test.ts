import test from 'node:test';
import assert from 'node:assert/strict';

import { HABITUAL_POINTS_RANGE, MEDIUM_POINTS_RANGE, withHabitualThreshold, withMediumThreshold } from './offender-thresholds.ts';

await test('raising medium past habitual pushes habitual above it', () => {
  assert.deepEqual(withMediumThreshold({ medium: 5, habitual: 10 }, 12), { medium: 12, habitual: 13 });
});

await test('lowering habitual below medium pushes medium below it', () => {
  assert.deepEqual(withHabitualThreshold({ medium: 5, habitual: 10 }, 3), { medium: 2, habitual: 3 });
});

await test('the ends of both ranges leave room for the other threshold', () => {
  assert.deepEqual(withMediumThreshold({ medium: 5, habitual: 10 }, MEDIUM_POINTS_RANGE.max), { medium: MEDIUM_POINTS_RANGE.max, habitual: HABITUAL_POINTS_RANGE.max });
  assert.deepEqual(withHabitualThreshold({ medium: 5, habitual: 10 }, HABITUAL_POINTS_RANGE.min), { medium: MEDIUM_POINTS_RANGE.min, habitual: HABITUAL_POINTS_RANGE.min });
});

await test('a change that keeps the order leaves the other threshold alone', () => {
  assert.deepEqual(withMediumThreshold({ medium: 5, habitual: 10 }, 7), { medium: 7, habitual: 10 });
  assert.deepEqual(withHabitualThreshold({ medium: 5, habitual: 10 }, 45), { medium: 5, habitual: 45 });
});
