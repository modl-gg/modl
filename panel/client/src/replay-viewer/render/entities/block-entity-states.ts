import type { BlockState } from '../../format/block-state.ts';

const COPPER_STAGES: readonly (readonly [prefix: string, texture: string])[] = [
  ['', 'copper'], ['exposed_', 'copper_exposed'], ['weathered_', 'copper_weathered'], ['oxidized_', 'copper_oxidized'],
];

export const CHEST_TEXTURES: ReadonlyMap<string, string> = new Map([
  ['chest', 'normal'],
  ['trapped_chest', 'trapped'],
  ['ender_chest', 'ender'],
  ...COPPER_STAGES.flatMap(([prefix, texture]): [string, string][] => [[`${prefix}copper_chest`, texture], [`waxed_${prefix}copper_chest`, texture]]),
]);

export function chestTexture(state: BlockState): string | null {
  return CHEST_TEXTURES.get(state.name) ?? null;
}

export function isBlockEntityState(state: BlockState | null | undefined): boolean {
  return state !== null && state !== undefined && chestTexture(state) !== null;
}

export type ChestKind = 'single' | 'left' | 'right';

export interface ChestCube {
  readonly uv: readonly [number, number];
  readonly from: readonly [number, number, number];
  readonly size: readonly [number, number, number];
}

export const CHEST_CUBES: Readonly<Record<ChestKind, readonly ChestCube[]>> = {
  single: [
    { uv: [0, 19], from: [1, 0, 1], size: [14, 10, 14] },
    { uv: [0, 0], from: [1, 9, 1], size: [14, 5, 14] },
    { uv: [0, 0], from: [7, 7, 15], size: [2, 4, 1] },
  ],
  left: [
    { uv: [0, 19], from: [0, 0, 1], size: [15, 10, 14] },
    { uv: [0, 0], from: [0, 9, 1], size: [15, 5, 14] },
    { uv: [0, 0], from: [0, 7, 15], size: [1, 4, 1] },
  ],
  right: [
    { uv: [0, 19], from: [1, 0, 1], size: [15, 10, 14] },
    { uv: [0, 0], from: [1, 9, 1], size: [15, 5, 14] },
    { uv: [0, 0], from: [15, 7, 15], size: [1, 4, 1] },
  ],
};

export interface ChestSkin {
  readonly path: string;
  readonly model: ChestKind;
}

export function chestSkin(base: string, kind: ChestKind, available: (path: string) => boolean): ChestSkin | null {
  const single = `textures/entity/chest/${base}.png`;
  const half = kind === 'single' ? null : `textures/entity/chest/${base}_${kind}.png`;
  if (half !== null && available(half)) return { path: half, model: kind };
  return available(single) ? { path: single, model: 'single' } : null;
}
