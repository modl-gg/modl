import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';

const UI = import.meta.dirname;
const FLOATING_CONTENT = [
  { file: 'popover.tsx', primitive: 'popover' },
  { file: 'select.tsx', primitive: 'select' },
  { file: 'dropdown-menu.tsx', primitive: 'dropdown-menu' },
];

for (const { file, primitive } of FLOATING_CONTENT) {
  void test(`${file} keeps its content inside the viewport and scrolls the rest`, () => {
    const source = readFileSync(path.join(UI, file), 'utf8');
    assert.ok(source.includes(`max-h-(--radix-${primitive}-content-available-height)`));
    assert.ok(source.includes('overflow-y-auto'));
  });
}

void test('popovers keep a margin from the viewport edges', () => {
  const source = readFileSync(path.join(UI, 'popover.tsx'), 'utf8');
  assert.match(source, /collisionPadding = \d+/);
  assert.ok(source.includes('collisionPadding={collisionPadding}'));
});
