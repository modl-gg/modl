import test from 'node:test';
import assert from 'node:assert/strict';
import { legacyTextureName } from './legacy-texture-names.ts';

await test('every leaf species maps to its own legacy texture', () => {
  assert.equal(legacyTextureName('block/oak_leaves'), 'blocks/leaves_oak');
  assert.equal(legacyTextureName('block/spruce_leaves'), 'blocks/leaves_spruce');
  assert.equal(legacyTextureName('block/birch_leaves'), 'blocks/leaves_birch');
  assert.equal(legacyTextureName('block/jungle_leaves'), 'blocks/leaves_jungle');
  assert.equal(legacyTextureName('block/acacia_leaves'), 'blocks/leaves_acacia');
  assert.equal(legacyTextureName('block/dark_oak_leaves'), 'blocks/leaves_big_oak');
});

await test('unmapped names fall back to the legacy folders', () => {
  assert.equal(legacyTextureName('block/stone'), 'blocks/stone');
  assert.equal(legacyTextureName('item/diamond'), 'items/diamond');
  assert.equal(legacyTextureName('entity/steve'), 'entity/steve');
});
