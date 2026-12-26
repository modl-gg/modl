import test from 'node:test';
import assert from 'node:assert/strict';

import { clampToViewport, fittedToViewport, resizedAlong, staggeredGeometry } from './window-geometry.ts';

const MIN_SIZE = { width: 760, height: 200 };
const LAPTOP = { width: 1400, height: 800 };

await test('a window larger than the viewport opens at the size of the viewport', () => {
  const preferred = { size: { width: 1800, height: 900 }, position: { x: 100, y: 100 } };
  assert.deepEqual(staggeredGeometry(preferred, 0, MIN_SIZE, LAPTOP), { size: { width: 1400, height: 800 }, position: { x: 0, y: 0 } });
  assert.deepEqual(preferred, { size: { width: 1800, height: 900 }, position: { x: 100, y: 100 } });
});

await test('a window that fits keeps its size and moves by its stagger', () => {
  const preferred = { size: { width: 780, height: 550 }, position: { x: 100, y: 100 } };
  assert.deepEqual(staggeredGeometry(preferred, 0, MIN_SIZE, LAPTOP), preferred);
  assert.deepEqual(staggeredGeometry(preferred, 2, MIN_SIZE, LAPTOP), { size: preferred.size, position: { x: 140, y: 140 } });
});

await test('a stagger never pushes a window out of the viewport', () => {
  const preferred = { size: { width: 780, height: 550 }, position: { x: 100, y: 100 } };
  assert.deepEqual(staggeredGeometry(preferred, 50, MIN_SIZE, LAPTOP), { size: preferred.size, position: { x: 620, y: 250 } });
});

await test('the minimum size wins over a smaller viewport', () => {
  const geometry = { size: { width: 780, height: 550 }, position: { x: 100, y: 100 } };
  assert.deepEqual(fittedToViewport(geometry, MIN_SIZE, { width: 600, height: 150 }), { size: MIN_SIZE, position: { x: 0, y: 0 } });
});

await test('a dragged window stays inside the viewport', () => {
  const size = { width: 780, height: 550 };
  assert.deepEqual(clampToViewport({ x: -20, y: 900 }, size, LAPTOP), { x: 0, y: 250 });
  assert.deepEqual(clampToViewport({ x: 700, y: -5 }, size, LAPTOP), { x: 620, y: 0 });
});

await test('the far edge grows up to the viewport and shrinks down to the minimum', () => {
  const span = { start: 100, length: 780 };
  assert.deepEqual(resizedAlong(1, span, 50, 760, 1400), { start: 100, length: 830 });
  assert.deepEqual(resizedAlong(1, span, 2000, 760, 1400), { start: 100, length: 1300 });
  assert.deepEqual(resizedAlong(1, span, -500, 760, 1400), { start: 100, length: 760 });
});

await test('the near edge moves the start and keeps the other edge in place', () => {
  const span = { start: 100, length: 780 };
  assert.deepEqual(resizedAlong(-1, span, -50, 760, 1400), { start: 50, length: 830 });
  assert.deepEqual(resizedAlong(-1, span, -500, 760, 1400), { start: 0, length: 880 });
  assert.deepEqual(resizedAlong(-1, span, 500, 760, 1400), { start: 120, length: 760 });
});

await test('an axis without an edge does not change', () => {
  assert.deepEqual(resizedAlong(0, { start: 100, length: 780 }, 50, 760, 1400), { start: 100, length: 780 });
});
