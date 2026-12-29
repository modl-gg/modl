import test from 'node:test';
import assert from 'node:assert/strict';
import { CHEST_CUBES, type ChestKind, chestSkin, chestTexture, isBlockEntityState } from './block-entity-states.ts';

function pack(...names: string[]): (path: string) => boolean {
  const files = new Set(names.map((name) => `textures/entity/chest/${name}.png`));
  return (path) => files.has(path);
}

await test('pre-1.15 packs draw each double chest half as a single chest', () => {
  const legacy = pack('normal', 'normal_double');
  assert.deepEqual(chestSkin('normal', 'left', legacy), { path: 'textures/entity/chest/normal.png', model: 'single' });
  assert.deepEqual(chestSkin('normal', 'right', legacy), { path: 'textures/entity/chest/normal.png', model: 'single' });
  assert.deepEqual(chestSkin('normal', 'single', legacy), { path: 'textures/entity/chest/normal.png', model: 'single' });
});

await test('modern packs draw double chest halves with their own textures', () => {
  const modern = pack('normal', 'normal_left', 'normal_right');
  assert.deepEqual(chestSkin('normal', 'left', modern), { path: 'textures/entity/chest/normal_left.png', model: 'left' });
  assert.deepEqual(chestSkin('normal', 'right', modern), { path: 'textures/entity/chest/normal_right.png', model: 'right' });
});

await test('copper chests, waxed or not, are chests of their stage', () => {
  assert.equal(chestTexture({ name: 'copper_chest', properties: {} }), 'copper');
  assert.equal(chestTexture({ name: 'waxed_oxidized_copper_chest', properties: {} }), 'copper_oxidized');
  assert.ok(isBlockEntityState({ name: 'waxed_exposed_copper_chest', properties: {} }));
  assert.ok(!isBlockEntityState({ name: 'copper_block', properties: {} }));
});

await test('a chest without any texture is not drawn', () => {
  assert.equal(chestSkin('trapped', 'left', pack('normal')), null);
});

function chestSpan(kind: ChestKind, axis: 0 | 2): readonly [number, number] {
  const cubes = CHEST_CUBES[kind];
  return [Math.min(...cubes.map((cube) => cube.from[axis])), Math.max(...cubes.map((cube) => cube.from[axis] + cube.size[axis]))];
}

await test('the lock stands out of the front, and double chest halves reach the side their other half is on', () => {
  for (const kind of ['single', 'left', 'right'] as const) assert.deepEqual(chestSpan(kind, 2), [1, 16], kind);
  assert.deepEqual(chestSpan('single', 0), [1, 15]);
  assert.deepEqual(chestSpan('left', 0), [0, 15]);
  assert.deepEqual(chestSpan('right', 0), [1, 16]);
});
