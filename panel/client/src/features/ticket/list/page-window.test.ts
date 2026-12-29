import test from 'node:test';
import assert from 'node:assert/strict';
import { pageWindow } from './page-window.ts';

await test('the first page shows the first five pages', () => {
  assert.deepEqual(pageWindow(1, 10), [1, 2, 3, 4, 5]);
});

await test('a middle page is centered in the window', () => {
  assert.deepEqual(pageWindow(5, 10), [3, 4, 5, 6, 7]);
});

await test('the last page still shows a full window', () => {
  assert.deepEqual(pageWindow(10, 10), [6, 7, 8, 9, 10]);
  assert.deepEqual(pageWindow(9, 10), [6, 7, 8, 9, 10]);
});

await test('fewer pages than the window shows every page', () => {
  assert.deepEqual(pageWindow(1, 3), [1, 2, 3]);
  assert.deepEqual(pageWindow(3, 3), [1, 2, 3]);
  assert.deepEqual(pageWindow(1, 1), [1]);
});

await test('no pages shows no buttons', () => {
  assert.deepEqual(pageWindow(1, 0), []);
});
