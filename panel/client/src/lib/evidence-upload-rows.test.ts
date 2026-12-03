import test from 'node:test';
import assert from 'node:assert/strict';

import { hasUploadsInFlight } from './evidence-upload-rows.ts';

await test('no rows means nothing is in flight', () => {
  assert.equal(hasUploadsInFlight([]), false);
});

await test('a pending row is in flight', () => {
  assert.equal(hasUploadsInFlight(['uploaded', 'pending']), true);
});

await test('an uploading row is in flight', () => {
  assert.equal(hasUploadsInFlight(['uploading', 'uploaded']), true);
});

await test('uploaded rows only are settled', () => {
  assert.equal(hasUploadsInFlight(['uploaded', 'uploaded']), false);
});

await test('error rows only are settled', () => {
  assert.equal(hasUploadsInFlight(['error']), false);
  assert.equal(hasUploadsInFlight(['uploaded', 'error']), false);
});
