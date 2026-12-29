import { specialItemModel, specialItemQuads } from '../../assets/special-item-models.ts';
import type { ResourcePack } from '../../assets/resource-pack.ts';
import { bareName } from '../../format/ids.ts';
import type { BlockLibrary } from '../world/block-library.ts';
import { bakeElementless, elementlessShape } from '../world/elementless-blocks.ts';
import { type DisplayContext, itemModelId } from '../world/item-models.ts';
import type { BakedQuad } from '../world/model-baker.ts';
import { type ResolvedModel, resolveTexture } from '../world/model-resolver.ts';

export type ItemShape =
  | { readonly kind: 'layers'; readonly sprites: readonly string[] }
  | { readonly kind: 'quads'; readonly quads: readonly BakedQuad[] };

export interface ItemGeometry {
  readonly shape: ItemShape;
  readonly model: ResolvedModel;
}

const MAX_LAYERS = 8;
const FRONT_ROTATION = { rotation: '0' };

function layerSprites(model: ResolvedModel): string[] {
  const sprites: string[] = [];
  for (let layer = 0; layer < MAX_LAYERS; layer++) {
    const sprite = resolveTexture(model, `#layer${String(layer)}`);
    if (sprite === null) break;
    sprites.push(sprite);
  }
  return sprites;
}

function modelQuads(pack: ResourcePack, library: BlockLibrary, item: string, model: ResolvedModel): readonly BakedQuad[] {
  const baked = library.bakeModelId(model.id)?.quads ?? [];
  if (baked.length > 0) return baked;
  const special = specialItemModel(item);
  if (special !== null) {
    const texture = special.textures.find((candidate) => pack.texture(candidate) !== null);
    return texture === undefined ? [] : specialItemQuads(special, texture);
  }
  const particle = resolveTexture(model, '#particle');
  return particle === null ? [] : bakeElementless(elementlessShape(bareName(item), FRONT_ROTATION), particle).quads;
}

export function itemGeometry(pack: ResourcePack, library: BlockLibrary, item: string, context: DisplayContext): ItemGeometry | null {
  const modelId = itemModelId(pack, item, context);
  const model = modelId === null ? null : library.resolveModel(modelId);
  if (model === null) return null;
  if (model.generatedItem) {
    const sprites = layerSprites(model);
    return sprites.length === 0 ? null : { shape: { kind: 'layers', sprites }, model };
  }
  const quads = modelQuads(pack, library, item, model);
  return quads.length === 0 ? null : { shape: { kind: 'quads', quads }, model };
}

export function itemSprites(shape: ItemShape): readonly string[] {
  switch (shape.kind) {
    case 'layers':
      return shape.sprites;
    case 'quads':
      return shape.quads.map((quad) => quad.sprite);
  }
}
