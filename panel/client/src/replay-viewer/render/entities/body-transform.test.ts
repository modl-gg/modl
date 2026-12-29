import test from 'node:test';
import assert from 'node:assert/strict';
import { bodyTransform } from './body-transform.ts';

void test('a crawling player lies flat whatever it looks at', () => {
  assert.deepEqual(bodyTransform('swimming', 60, false), { tilt: 90, back: 1, up: 0.3 });
  assert.deepEqual(bodyTransform('swimming', -60, false), { tilt: 90, back: 1, up: 0.3 });
});

void test('a swimming player follows its look', () => {
  assert.deepEqual(bodyTransform('swimming', 30, true), { tilt: 120, back: 1, up: 0.3 });
});

void test('a gliding player follows its look without an offset', () => {
  assert.deepEqual(bodyTransform('fall_flying', -20, false), { tilt: 70, back: 0, up: 0 });
});

void test('upright poses are not turned', () => {
  for (const pose of ['standing', 'crouching', 'sleeping', 'sitting'] as const) assert.equal(bodyTransform(pose, 45, false), null, pose);
});
