import test from 'node:test';
import assert from 'node:assert/strict';
import { fittedView, isDrawableImage, pannedView, shownView, zoomedView } from './image-view.ts';

const image = { width: 2000, height: 1000 };
const stage = { width: 1000, height: 800 };
const center = { x: 0, y: 0 };

await test('a large image is shrunk to the window and a small one keeps its size', () => {
  assert.equal(fittedView(image, stage).scale, 0.5);
  assert.equal(fittedView({ width: 100, height: 50 }, stage).scale, 1);
});

await test('zooming keeps the point under the pointer in place', () => {
  const start = fittedView(image, stage);
  const at = { x: 200, y: 0 };
  const next = zoomedView(start, 2, at, image, stage);
  assert.equal((at.x - next.x) / next.scale, (at.x - start.x) / start.scale);
});

await test('zoom stays between the fitted size and the largest size', () => {
  const start = fittedView(image, stage);
  assert.equal(zoomedView(start, 0.01, center, image, stage).scale, 0.5);
  assert.equal(zoomedView(start, 1000, center, image, stage).scale, 8);
});

await test('dragging stops at the edges and never moves an axis that fits', () => {
  const zoomed = zoomedView(fittedView(image, stage), 0.75, center, image, stage);
  assert.deepEqual(pannedView(zoomed, { x: 9999, y: 9999 }, image, stage), { scale: 0.75, x: 250, y: 0 });
});

await test('a chosen zoom follows the window when it changes size', () => {
  assert.deepEqual(shownView({ scale: 0.6, x: 90, y: 0 }, image, { width: 1800, height: 1200 }), fittedView(image, { width: 1800, height: 1200 }));
  assert.deepEqual(shownView({ scale: 1, x: 900, y: 0 }, image, { width: 1800, height: 1200 }), { scale: 1, x: 100, y: 0 });
});

await test('an image with too many pixels is refused', () => {
  assert.equal(isDrawableImage({ width: 8192, height: 8192 }), true);
  assert.equal(isDrawableImage({ width: 30000, height: 30000 }), false);
  assert.equal(isDrawableImage({ width: 0, height: 0 }), false);
});
