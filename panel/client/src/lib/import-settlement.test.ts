import test from 'node:test';
import assert from 'node:assert/strict';

import { importSettled } from './import-settlement.ts';

await test('an import that reaches a final state settles once', () => {
  assert.equal(importSettled('applying', 'completed'), true);
  assert.equal(importSettled('paused', 'completed'), true);
  assert.equal(importSettled('paused', 'abandoned'), true);
});

await test('a final state seen on the first load is not a settlement', () => {
  assert.equal(importSettled(undefined, 'completed'), false);
  assert.equal(importSettled(undefined, 'abandoned'), false);
});

await test('an import that stays final or is still running does not settle again', () => {
  assert.equal(importSettled('completed', 'completed'), false);
  assert.equal(importSettled('abandoned', 'abandoned'), false);
  assert.equal(importSettled('review', 'applying'), false);
  assert.equal(importSettled('applying', 'paused'), false);
  assert.equal(importSettled('applying', 'failed'), false);
  assert.equal(importSettled(undefined, 'none'), false);
});
