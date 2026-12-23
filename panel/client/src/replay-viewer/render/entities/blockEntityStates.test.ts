import test from 'node:test';
import assert from 'node:assert/strict';
import { chestSkin } from './blockEntityStates.ts';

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

await test('a chest without any texture is not drawn', () => {
  assert.equal(chestSkin('trapped', 'left', pack('normal')), null);
});
