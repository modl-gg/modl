import test from 'node:test';
import assert from 'node:assert/strict';
import { chestTexture } from '../entities/block-entity-states.ts';
import { bakeElementless, elementlessShape, isDrawnEmpty } from './elementless-blocks.ts';

const COLORS = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black'];
const WOODS = ['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'pale_oak', 'mangrove', 'cherry', 'bamboo', 'crimson', 'warped'];
const COPPER = ['', 'exposed_', 'weathered_', 'oxidized_'].flatMap((stage) => [stage, `waxed_${stage}`]);

const ELEMENTLESS_BLOCKS: readonly string[] = [
  ...COLORS.flatMap((color) => ['banner', 'bed', 'shulker_box', 'wall_banner'].map((block) => `${color}_${block}`)),
  ...WOODS.flatMap((wood) => ['hanging_sign', 'sign', 'wall_hanging_sign', 'wall_sign'].map((block) => `${wood}_${block}`)),
  ...COPPER.flatMap((stage) => [`${stage}copper_chest`, `${stage}copper_golem_statue`]),
  ...['creeper', 'dragon', 'piglin', 'player', 'zombie'].flatMap((mob) => [`${mob}_head`, `${mob}_wall_head`]),
  ...['skeleton', 'wither_skeleton'].flatMap((mob) => [`${mob}_skull`, `${mob}_wall_skull`]),
  'air', 'barrier', 'bubble_column', 'cave_air', 'chest', 'conduit', 'decorated_pot', 'end_gateway', 'end_portal', 'ender_chest', 'lava', 'light',
  'moving_piston', 'shulker_box', 'sign', 'structure_void', 'trapped_chest', 'void_air', 'wall_sign', 'water',
];
const DRAWN_AS_FULL_CUBE = /shulker_box$|^end_gateway$/;

function extent(name: string, properties: Record<string, string>, axis: 0 | 1 | 2): readonly [number, number] {
  const values = bakeElementless(elementlessShape(name, properties), 'particle').quads.flatMap((quad) => [...quad.positions].filter((_, index) => index % 3 === axis));
  return [Math.min(...values), Math.max(...values)];
}

function isFullCube(name: string): boolean {
  return ([0, 1, 2] as const).every((axis) => extent(name, {}, axis).join() === '0,1');
}

void test('every block vanilla ships without elements has a shape, is a chest, or is meant to be invisible', () => {
  for (const name of ELEMENTLESS_BLOCKS) {
    if (isDrawnEmpty(name) || chestTexture({ name, properties: {} }) !== null) continue;
    assert.ok(elementlessShape(name, {}).boxes.length > 0, name);
    assert.equal(isFullCube(name), DRAWN_AS_FULL_CUBE.test(name), name);
  }
});

void test('a wall sign hangs on the block behind it on all four sides', () => {
  assert.deepEqual(extent('oak_wall_sign', { facing: 'north' }, 2), [0.875, 1]);
  assert.deepEqual(extent('oak_wall_sign', { facing: 'south' }, 2), [0, 0.125]);
  assert.deepEqual(extent('oak_wall_sign', { facing: 'east' }, 0), [0, 0.125]);
  assert.deepEqual(extent('oak_wall_sign', { facing: 'west' }, 0), [0.875, 1]);
});

void test('a standing sign turns with its rotation', () => {
  const [west, east] = extent('oak_sign', { rotation: '4' }, 0);
  assert.ok(east - west < 0.1);
  assert.deepEqual(extent('oak_sign', { rotation: '4' }, 2), [0, 1]);
});

void test('shapes larger than a block stay inside their texture', () => {
  for (const name of ['white_banner', 'white_wall_banner', 'oak_sign']) {
    for (const quad of bakeElementless(elementlessShape(name, {}), 'particle').quads) {
      for (const value of quad.uvs) assert.ok(value >= 0 && value <= 1, name);
    }
  }
});
