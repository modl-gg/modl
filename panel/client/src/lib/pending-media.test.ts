import test from 'node:test';
import assert from 'node:assert/strict';
import { awaitsUpload } from './pending-media.ts';

const NOW = Date.parse('2026-06-01T12:00:00Z');
const FIFTEEN_MINUTES = 15 * 60_000;

await test('a recording is waited for until fifteen minutes after its capture', () => {
  assert.equal(awaitsUpload({ status: 'pending', capturedAt: NOW }, NOW), true);
  assert.equal(awaitsUpload({ status: 'pending', capturedAt: NOW - FIFTEEN_MINUTES + 1 }, NOW), true);
  assert.equal(awaitsUpload({ status: 'pending', capturedAt: NOW - FIFTEEN_MINUTES }, NOW), false);
});

await test('a recording without a capture time and a finished one are not waited for', () => {
  assert.equal(awaitsUpload({ status: 'pending', capturedAt: null }, NOW), false);
  assert.equal(awaitsUpload({ status: 'complete', capturedAt: NOW }, NOW), false);
  assert.equal(awaitsUpload({ status: 'failed', capturedAt: NOW }, NOW), false);
});
