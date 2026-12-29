import test from 'node:test';
import assert from 'node:assert/strict';

import { hasUploadsInFlight, splitBySizeLimit } from './evidence-upload-rows.ts';

const MEGABYTE = 1024 * 1024;

function names(files: readonly { name: string }[]): string[] {
  return files.map((file) => file.name);
}

await test('files above the token limit are oversized, files at or below it fit', () => {
  const files = [
    { name: 'clip.mp4', size: 150 * MEGABYTE },
    { name: 'exact.png', size: 100 * MEGABYTE },
    { name: 'small.png', size: MEGABYTE },
  ];
  const split = splitBySizeLimit(files, 100 * MEGABYTE);
  assert.deepEqual(names(split.oversized), ['clip.mp4']);
  assert.deepEqual(names(split.fitting), ['exact.png', 'small.png']);
});

await test('an oversized file in a selection keeps the files that fit, in their order', () => {
  const files = [
    { name: 'ev1.txt', size: 13 },
    { name: 'big.txt', size: 105 * MEGABYTE },
    { name: 'ev2.png', size: 73 },
  ];
  const split = splitBySizeLimit(files, 100 * MEGABYTE);
  assert.deepEqual(names(split.fitting), ['ev1.txt', 'ev2.png']);
  assert.deepEqual(names(split.oversized), ['big.txt']);
});

await test('the split returns the original file objects', () => {
  const small = { name: 'small.png', size: 1, extra: 'kept' };
  const split = splitBySizeLimit([small], MEGABYTE);
  assert.equal(split.fitting[0], small);
});

await test('the limit comes from the token, not a fixed size', () => {
  const files = [{ name: 'clip.mp4', size: 150 * MEGABYTE }];
  assert.deepEqual(names(splitBySizeLimit(files, 1024 * MEGABYTE).oversized), []);
  assert.deepEqual(names(splitBySizeLimit(files, 10 * MEGABYTE).oversized), ['clip.mp4']);
});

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
