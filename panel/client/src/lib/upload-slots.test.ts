import test from 'node:test';
import assert from 'node:assert/strict';

import { freeUploadSlots, withinSlots, withUploading } from './upload-slots.ts';

await test('attached and in-flight files both take a slot', () => {
  assert.equal(freeUploadSlots(5, 0, 0), 5);
  assert.equal(freeUploadSlots(5, 2, 0), 3);
  assert.equal(freeUploadSlots(5, 2, 1), 2);
  assert.equal(freeUploadSlots(1, 1, 0), 0);
});

await test('free slots are never negative', () => {
  assert.equal(freeUploadSlots(5, 7, 0), 0);
  assert.equal(freeUploadSlots(1, 1, 1), 0);
});

await test('a removed attachment frees its slot', () => {
  const attached = ['first.png'];
  assert.equal(freeUploadSlots(1, attached.length, 0), 0);
  attached.pop();
  assert.equal(freeUploadSlots(1, attached.length, 0), 1);
});

await test('a selection under the limit is accepted whole', () => {
  assert.deepEqual(withinSlots(['a', 'b'], 3), { accepted: ['a', 'b'], dropped: 0 });
});

await test('a selection at the limit is accepted whole', () => {
  assert.deepEqual(withinSlots(['a', 'b', 'c'], 3), { accepted: ['a', 'b', 'c'], dropped: 0 });
});

await test('a selection over the limit keeps the first files and counts the rest as dropped', () => {
  assert.deepEqual(withinSlots(['a', 'b', 'c', 'd'], 2), { accepted: ['a', 'b'], dropped: 2 });
  assert.deepEqual(withinSlots(['a', 'b'], 0), { accepted: [], dropped: 2 });
  assert.deepEqual(withinSlots(['a'], -1), { accepted: [], dropped: 1 });
});

await test('a form is uploading until the last of its fields has finished', () => {
  const both = withUploading(withUploading(new Set(), 'screenshot', true), 'video', true);
  assert.deepEqual([...both], ['screenshot', 'video']);

  const videoOnly = withUploading(both, 'screenshot', false);
  assert.deepEqual([...videoOnly], ['video']);
  assert.equal(withUploading(videoOnly, 'video', false).size, 0);
});
