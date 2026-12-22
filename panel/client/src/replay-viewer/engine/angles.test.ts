import test from 'node:test';
import assert from 'node:assert/strict';
import { angleDelta } from './angles.ts';

await test('angle deltas take the short way round for any winding', () => {
  assert.equal(angleDelta(358, -358), 4);
  assert.equal(angleDelta(0, -900), -180);
  assert.equal(angleDelta(10, -710), 0);
  assert.equal(angleDelta(-720, 30), 30);
  assert.equal(angleDelta(170, -170), 20);
});

await test('angle deltas of non-finite angles are zero', () => {
  assert.equal(angleDelta(0, Number.NaN), 0);
  assert.equal(angleDelta(Number.POSITIVE_INFINITY, 0), 0);
});
