import { type BlockProperties, isAirName } from '../../format/block-state.ts';
import { DIRECTIONS, type Direction, type Vec3 } from './direction.ts';
import { type BakedModel, bakeModel, defaultUv } from './model-baker.ts';
import type { ModelElement, ModelFace } from './model-resolver.ts';

export interface ShapeBox {
  readonly from: Vec3;
  readonly to: Vec3;
}

export interface ElementlessShape {
  readonly boxes: readonly ShapeBox[];
  readonly turn: number;
}

const DRAWN_EMPTY: ReadonlySet<string> = new Set([
  'barrier', 'light', 'structure_void', 'moving_piston', 'water', 'flowing_water', 'lava', 'flowing_lava', 'bubble_column',
]);

const FACING_TURN: Readonly<Record<string, number>> = { north: 0, east: 90, south: 180, west: 270 };
const SOUTH_TURN = 180;
const ROTATION_STEP = 22.5;

const BLOCK_SIZE = 16;

function box(from: Vec3, to: Vec3): ShapeBox {
  return { from, to };
}

const FULL_CUBE: readonly ShapeBox[] = [box([0, 0, 0], [16, 16, 16])];
const HANGING_BOARD = box([1, 0, 7], [15, 10, 9]);

const FAMILIES: readonly (readonly [suffix: string, boxes: readonly ShapeBox[]])[] = [
  ['shulker_box', FULL_CUBE],
  ['_bed', [box([0, 0, 0], [16, 9, 16])]],
  ['_wall_head', [box([4, 4, 8], [12, 12, 16])]],
  ['_wall_skull', [box([4, 4, 8], [12, 12, 16])]],
  ['_head', [box([4, 0, 4], [12, 8, 12])]],
  ['_skull', [box([4, 0, 4], [12, 8, 12])]],
  ['_wall_hanging_sign', [HANGING_BOARD, box([0, 14, 6], [16, 16, 10])]],
  ['_hanging_sign', [HANGING_BOARD]],
  ['wall_sign', [box([0, 4.5, 14], [16, 12.5, 16])]],
  ['sign', [box([7.33, 0, 7.33], [8.67, 9.33, 8.67]), box([0, 9.33, 7.33], [16, 17.33, 8.67])]],
  ['_wall_banner', [box([1.33, -13, 13.67], [14.67, 13.67, 14.33])]],
  ['_banner', [box([7.33, 0, 7.33], [8.67, 29.33, 8.67]), box([1.33, 2.67, 6.67], [14.67, 29.33, 7.33])]],
  ['conduit', [box([5, 5, 5], [11, 11, 11])]],
  ['decorated_pot', [box([1, 0, 1], [15, 16, 15])]],
  ['end_portal', [box([0, 6, 0], [16, 12, 16])]],
  ['copper_golem_statue', [box([3, 0, 3], [13, 14, 13])]],
];

function turnOf(properties: BlockProperties): number {
  const rotation = Number.parseInt(properties['rotation'] ?? '', 10);
  if (Number.isFinite(rotation)) return (SOUTH_TURN + rotation * ROTATION_STEP) % 360;
  return FACING_TURN[properties['facing'] ?? ''] ?? 0;
}

export function isDrawnEmpty(name: string): boolean {
  return isAirName(name) || DRAWN_EMPTY.has(name);
}

export function elementlessShape(name: string, properties: BlockProperties): ElementlessShape {
  const family = FAMILIES.find(([suffix]) => name.endsWith(suffix));
  return { boxes: family?.[1] ?? FULL_CUBE, turn: turnOf(properties) };
}

function insideTexture(low: number, high: number): readonly [number, number] {
  return low >= 0 && high <= BLOCK_SIZE ? [low, high] : [0, Math.min(BLOCK_SIZE, high - low)];
}

function boxFace(direction: Direction, shape: ShapeBox, texture: string): ModelFace {
  const [left, top, right, bottom] = defaultUv(direction, shape.from, shape.to);
  const [u0, u1] = insideTexture(left, right);
  const [v0, v1] = insideTexture(top, bottom);
  return { texture, uv: [u0, v0, u1, v1], cullface: null, rotation: 0, tintindex: -1 };
}

function boxElement(shape: ShapeBox, texture: string): ModelElement {
  return {
    from: shape.from,
    to: shape.to,
    rotation: null,
    shade: true,
    shadeDirection: null,
    lightEmission: 0,
    faces: Object.fromEntries(DIRECTIONS.map((direction) => [direction, boxFace(direction, shape, texture)])),
  };
}

export function bakeElementless(shape: ElementlessShape, sprite: string): BakedModel {
  const { quads, ambientOcclusion } = bakeModel({
    id: sprite,
    elements: shape.boxes.map((entry) => boxElement(entry, sprite)),
    textures: {},
    ambientOcclusion: true,
    generatedItem: false,
    display: {},
  }, { x: 0, y: shape.turn, z: 0, uvlock: false });
  return { quads: quads.map((quad) => (quad.flush ? { ...quad, cullface: quad.direction } : quad)), ambientOcclusion };
}
