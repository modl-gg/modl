import test from 'node:test';
import assert from 'node:assert/strict';
import { canvasScale, currentPage, fittedPdfScale, layoutPages, offsetOf, PAGE_GAP, positionAt, shownPageSize } from './pdf-layout.ts';

const sizes = [{ width: 800, height: 1000 }, { width: 1200, height: 600 }, { width: 800, height: 1000 }];

await test('pages are stacked with a gap and the widest page sets the width', () => {
  const layout = layoutPages(sizes, 0.5);
  assert.deepEqual(layout.boxes.map((box) => box.top), [PAGE_GAP, PAGE_GAP * 2 + 500, PAGE_GAP * 3 + 800]);
  assert.equal(layout.width, 600 + PAGE_GAP * 2);
  assert.equal(layout.height, 1300 + PAGE_GAP * 4);
});

await test('wide pages shrink to the window and small ones are not blown up', () => {
  assert.equal(fittedPdfScale(sizes, 600 + PAGE_GAP * 2), 0.5);
  assert.equal(fittedPdfScale(sizes, 5000), 1);
});

await test('a place in the document stays the same after zooming', () => {
  const before = layoutPages(sizes, 1);
  const after = layoutPages(sizes, 2);
  const place = positionAt(before.boxes, before.boxes[1]?.top ?? 0);
  assert.deepEqual(place, { page: 1, fraction: 0 });
  assert.equal(offsetOf(after.boxes, place), after.boxes[1]?.top);
  assert.deepEqual(positionAt(before.boxes, 0), { page: 0, fraction: 0 });
});

await test('every page can be reached one by one, also when several fit in the window', () => {
  for (const height of [150, 207, 700, 5000]) {
    const layout = layoutPages(Array.from({ length: 10 }, () => ({ width: 366, height: 207 })), 1);
    const lastTop = Math.max(0, layout.height - height);
    const goTo = (page: number) => currentPage(layout, Math.min(lastTop, (layout.boxes[page]?.top ?? 0) - PAGE_GAP), height, page);
    assert.equal(currentPage(layout, 0, height, null), 0);
    for (let page = 0; page < 10; page++) assert.equal(goTo(page), page);
    assert.equal(currentPage(layout, lastTop, height, null), height === 5000 ? 0 : 9);
  }
});

await test('a huge page is shrunk evenly so its drawing stays inside the limits', () => {
  assert.deepEqual(shownPageSize({ width: 612, height: 792 }), { width: 612, height: 792, shrink: 1 });
  assert.deepEqual(shownPageSize({ width: 200_000, height: 100_000 }), { width: 20_000, height: 10_000, shrink: 0.1 });
});

await test('a page never needs a canvas beyond the limits', () => {
  assert.equal(canvasScale({ width: 800, height: 1000 }, 2), 2);
  for (const size of [{ width: 20000, height: 20000 }, { width: 10, height: 1_000_000 }]) {
    const scale = canvasScale(size, 3);
    assert.ok(size.width * scale * size.height * scale <= 4096 * 4096 + 1);
    assert.ok(Math.max(size.width, size.height) * scale <= 8192 + 1);
  }
});
