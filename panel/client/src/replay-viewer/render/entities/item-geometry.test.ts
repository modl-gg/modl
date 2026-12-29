import test from 'node:test';
import assert from 'node:assert/strict';
import { ResourcePack } from '../../assets/resource-pack.ts';
import { BlockLibrary } from '../world/block-library.ts';
import type { DisplayContext } from '../world/item-models.ts';
import type { BakedQuad } from '../world/model-baker.ts';
import { blockSource, collectSprites } from '../world/world-service.ts';
import { type ItemGeometry, itemGeometry } from './item-geometry.ts';

const encoder = new TextEncoder();
const CONTEXTS: readonly DisplayContext[] = ['gui', 'ground', 'thirdperson_righthand', 'thirdperson_lefthand'];
const FLAT_CONTEXTS = ['gui', 'ground', 'fixed'];

function pack(json: Readonly<Record<string, unknown>>, textures: readonly string[] = []): ResourcePack {
  return new ResourcePack({
    version: '1.21.11',
    primary: new Map([
      ...Object.entries(json).map(([path, value]): [string, Uint8Array<ArrayBuffer>] => [`${path}.json`, encoder.encode(JSON.stringify(value))]),
      ...textures.map((id): [string, Uint8Array<ArrayBuffer>] => [`textures/${id}.png`, new Uint8Array(1)]),
    ]),
    models: null,
  });
}

const flatModel = (texture: string): unknown => ({ parent: 'builtin/generated', textures: { layer0: texture } });
const handModel = { textures: { all: 'item/spear_in_hand' }, elements: [{ from: [7, 0, 7], to: [9, 16, 9], faces: { north: { texture: '#all' } } }] };
const special = (base: string): unknown => ({ type: 'minecraft:special', base, model: { type: 'minecraft:special' } });

function geometry(source: ResourcePack, item: string, context: DisplayContext): ItemGeometry | null {
  return itemGeometry(source, new BlockLibrary(blockSource(source)), item, context);
}

function modelIds(source: ResourcePack, item: string): (string | undefined)[] {
  return CONTEXTS.map((context) => geometry(source, item, context)?.model.id);
}

function quadsOf(source: ResourcePack, item: string, context: DisplayContext): readonly BakedQuad[] {
  const shape = geometry(source, item, context)?.shape;
  assert.ok(shape?.kind === 'quads', `${item} ${context}`);
  return shape.quads;
}

const IN_HAND = ['item/spear', 'item/spear', 'item/spear_in_hand', 'item/spear_in_hand'];

void test('an item definition picks the model of the display context', () => {
  const source = pack({
    'items/stone': { model: { type: 'minecraft:model', model: 'minecraft:item/spear' } },
    'items/spear': { model: {
      type: 'minecraft:select',
      property: 'minecraft:display_context',
      cases: [{ when: FLAT_CONTEXTS, model: { type: 'minecraft:model', model: 'minecraft:item/spear' } }],
      fallback: { type: 'minecraft:condition', on_false: { type: 'minecraft:model', model: 'minecraft:item/spear_in_hand' }, on_true: { type: 'minecraft:model', model: 'minecraft:item/spear' } },
    } },
    'items/bundle': { model: {
      type: 'minecraft:select',
      property: 'minecraft:display_context',
      cases: [{ when: 'gui', model: { type: 'minecraft:model', model: 'minecraft:item/spear' } }],
      fallback: { type: 'minecraft:model', model: 'minecraft:item/spear_in_hand' },
    } },
    'models/item/spear': flatModel('item/spear'),
    'models/item/spear_in_hand': handModel,
  });
  assert.deepEqual(modelIds(source, 'minecraft:spear'), IN_HAND);
  assert.equal(geometry(source, 'spear', 'gui')?.shape.kind, 'layers');
  assert.deepEqual(modelIds(source, 'bundle'), ['item/spear', 'item/spear_in_hand', 'item/spear_in_hand', 'item/spear_in_hand']);
});

void test('a pack without item definitions takes the in-hand model by name', () => {
  const source = pack({ 'models/item/spear': flatModel('item/spear'), 'models/item/spear_in_hand': handModel, 'models/item/apple': flatModel('item/apple') });
  assert.deepEqual(modelIds(source, 'spear'), IN_HAND);
  assert.deepEqual(modelIds(source, 'apple'), CONTEXTS.map(() => 'item/apple'));
});

const SPECIAL_TEXTURES = {
  shield: 'entity/shield/shield_base_nopattern',
  zombie_head: 'entity/zombie/zombie',
  chest: 'entity/chest/normal',
  waxed_copper_chest: 'entity/chest/copper',
} as const;

function specialPack(): ResourcePack {
  const display = { gui: { rotation: [15, -25, -5], translation: [2, 3, 0], scale: [0.65, 0.65, 0.65] } };
  return pack({
    'items/stone': { model: { type: 'minecraft:model', model: 'item/base' } },
    ...Object.fromEntries(Object.keys(SPECIAL_TEXTURES).map((item) => [`items/${item}`, { model: special('minecraft:item/base') }])),
    'items/white_banner': { model: special('minecraft:item/base') },
    'items/player_head': { model: special('minecraft:item/base') },
    'items/nameless': { model: special('minecraft:item/empty') },
    'models/item/base': { textures: { particle: 'block/dark_oak_planks' }, display },
    'models/item/empty': {},
  }, Object.values(SPECIAL_TEXTURES));
}

void test('shields, heads, and chests are made of their entity texture in every context and keep the display of the item model', () => {
  for (const [item, texture] of Object.entries(SPECIAL_TEXTURES)) {
    for (const context of CONTEXTS) {
      assert.deepEqual([...new Set(quadsOf(specialPack(), item, context).map((quad) => quad.sprite))], [texture]);
      assert.deepEqual(geometry(specialPack(), item, context)?.model.display['gui']?.translation, [2, 3, 0]);
    }
  }
});

void test('an item without a special model takes the shape of its block', () => {
  assert.deepEqual([...new Set(quadsOf(specialPack(), 'white_banner', 'gui').map((quad) => quad.sprite))], ['block/dark_oak_planks']);
});

void test('an item without a model, texture, or shape has no geometry', () => {
  for (const item of ['unknown', 'player_head', 'nameless']) assert.equal(geometry(specialPack(), item, 'gui'), null, item);
});

void test('the face of a head looks to the south, where the icon and a viewer see it', () => {
  const isFace = (quad: BakedQuad): boolean => Math.min(...quad.uvs) === 0.125 && Math.max(...quad.uvs) === 0.25;
  assert.deepEqual(quadsOf(specialPack(), 'zombie_head', 'gui').filter(isFace).map((quad) => quad.direction), ['south']);
});

void test('special models stand where the game puts them in the block', () => {
  const extent = (item: string, axis: number): [number, number] => {
    const values = quadsOf(specialPack(), item, 'gui').flatMap((quad) => [...quad.positions].filter((_, index) => index % 3 === axis));
    return [Math.min(...values), Math.max(...values)];
  };
  assert.deepEqual([extent('zombie_head', 0), extent('zombie_head', 1)], [[0.25, 0.75], [0, 0.5]]);
  assert.deepEqual([extent('shield', 0), extent('shield', 1)], [[-0.375, 0.375], [-0.6875, 0.6875]]);
});

void test('every face of a special model points outward', () => {
  const source = pack({ 'models/item/trident_in_hand': { textures: { particle: 'item/trident' } } }, ['entity/trident']);
  const quads = [...quadsOf(source, 'trident', 'thirdperson_righthand'), ...quadsOf(specialPack(), 'shield', 'gui'), ...quadsOf(specialPack(), 'zombie_head', 'gui')];
  const vectors = { down: [0, -1, 0], up: [0, 1, 0], north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] } as const;
  for (const quad of quads) {
    const at = (index: number): number => quad.positions[index] ?? 0;
    const [ax, ay, az] = [at(3) - at(0), at(4) - at(1), at(5) - at(2)];
    const [bx, by, bz] = [at(6) - at(3), at(7) - at(4), at(8) - at(5)];
    const [x, y, z] = vectors[quad.direction];
    assert.ok((ay * bz - az * by) * x + (az * bx - ax * bz) * y + (ax * by - ay * bx) * z > 0, quad.direction);
  }
});

void test('the world atlas gets the textures of the items that occur', () => {
  const source = specialPack();
  const sprites = collectSprites({ pack: source, palette: [], biomeKeys: [], itemKeys: ['shield', 'white_banner'] }, new BlockLibrary(blockSource(source)));
  assert.ok(sprites.has(SPECIAL_TEXTURES.shield));
  assert.ok(sprites.has('block/dark_oak_planks'));
  assert.ok(!sprites.has(SPECIAL_TEXTURES.chest));
});
