import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { sectionBytes } from './WorldLayout.ts';

const REPOSITORY = path.resolve(import.meta.dirname, '../../../../..');
const FIXTURE = path.join(REPOSITORY, 'libs/replay-format/src/test/resources/gg/modl/minecraft/replay/format/world-cost.txt');
const COLUMNS = ['largest-state', 'sky-light-bytes', 'block-light-bytes', 'biome-cells', 'bytes'];

function values(row: string): number[] {
  const words = row.split(' ');
  assert.deepEqual(words.filter((_, index) => index % 2 === 0), COLUMNS, row);
  return words.filter((_, index) => index % 2 === 1).map(Number);
}

void test('a decoded section costs what the Java scan charges for it', () => {
  const rows = readFileSync(FIXTURE, 'utf8').split('\n').filter((line) => line !== '');
  assert.ok(rows.length > 0);
  for (const row of rows) {
    const [largestState = -1, skyLight = -1, blockLight = -1, biomeCells = -1, bytes = -1] = values(row);
    assert.equal(sectionBytes(largestState, skyLight, blockLight, biomeCells), bytes, row);
  }
});
