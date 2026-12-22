import type { BlockState } from '../../format/BlockState.ts';

const CHEST_TEXTURES: ReadonlyMap<string, string> = new Map([['chest', 'normal'], ['trapped_chest', 'trapped'], ['ender_chest', 'ender']]);

export function chestTexture(state: BlockState): string | null {
  return CHEST_TEXTURES.get(state.name) ?? null;
}

export function isBlockEntityState(state: BlockState | null | undefined): boolean {
  return state !== null && state !== undefined && chestTexture(state) !== null;
}

export type ChestKind = 'single' | 'left' | 'right';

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
