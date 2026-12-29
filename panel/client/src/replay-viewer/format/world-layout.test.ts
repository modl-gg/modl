import test from 'node:test';
import assert from 'node:assert/strict';
import { SECTION_BLOCKS_PER_AXIS, SECTION_STATES } from './replay-limits.ts';
import { blockIndex, blockOrigin } from './world-layout.ts';

void test('every block of a section has its own index and the index leads back to the block', () => {
  const seen = new Set<number>();
  for (let y = 0; y < SECTION_BLOCKS_PER_AXIS; y++) {
    for (let z = 0; z < SECTION_BLOCKS_PER_AXIS; z++) {
      for (let x = 0; x < SECTION_BLOCKS_PER_AXIS; x++) {
        const index = blockIndex(x, y, z);
        assert.ok(index >= 0 && index < SECTION_STATES, String(index));
        seen.add(index);
        assert.deepEqual(blockOrigin(1, -2, 3, index), [SECTION_BLOCKS_PER_AXIS + x, -2 * SECTION_BLOCKS_PER_AXIS + y, 3 * SECTION_BLOCKS_PER_AXIS + z]);
      }
    }
  }
  assert.equal(seen.size, SECTION_STATES);
});
