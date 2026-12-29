import type { BlockLibrary } from '../render/world/block-library.ts';
import { bareName } from '../format/ids.ts';
import { itemGeometry } from '../render/entities/item-geometry.ts';
import { DIRECTION_VECTORS, FACE_SHADE } from '../render/world/direction.ts';
import type { BakedQuad } from '../render/world/model-baker.ts';
import type { DisplayTransform } from '../render/world/model-resolver.ts';
import { apply, multiply, rotationX, rotationY, rotationZ } from '../render/world/rotation.ts';
import { scaleColor } from '../render/lighting.ts';
import { itemTint } from '../render/world/tints.ts';
import type { ResourcePack } from './resource-pack.ts';

export const ICON_SIZE = 64;
const SCALE = ICON_SIZE / 16;
const DEFAULT_GUI: DisplayTransform = { rotation: [30, 225, 0], translation: [0, 0, 0], scale: [0.625, 0.625, 0.625] };

export type TextureSource = (textureId: string) => ImageBitmap | null;

interface Projected {
  readonly points: readonly (readonly [number, number])[];
  readonly depth: number;
  readonly quad: BakedQuad;
}

function canvas2d(width: number, height: number): [OffscreenCanvas, OffscreenCanvasRenderingContext2D] | null {
  const canvas = new OffscreenCanvas(width, height);
  const context = canvas.getContext('2d');
  if (context === null) return null;
  context.imageSmoothingEnabled = false;
  return [canvas, context];
}

function frameOf(bitmap: ImageBitmap): { width: number; height: number } {
  return { width: bitmap.width, height: Math.min(bitmap.width, bitmap.height) };
}

function shadedSprite(bitmap: ImageBitmap, color: number): OffscreenCanvas | null {
  const { width, height } = frameOf(bitmap);
  const made = canvas2d(width, height);
  if (made === null) return null;
  const [canvas, context] = made;
  context.drawImage(bitmap, 0, 0, width, height, 0, 0, width, height);
  if ((color & 0xffffff) !== 0xffffff) {
    context.globalCompositeOperation = 'multiply';
    context.fillStyle = `#${(color & 0xffffff).toString(16).padStart(6, '0')}`;
    context.fillRect(0, 0, width, height);
    context.globalCompositeOperation = 'destination-in';
    context.drawImage(bitmap, 0, 0, width, height, 0, 0, width, height);
  }
  return canvas;
}

export class ItemIcons {
  private readonly pack: ResourcePack;
  private readonly library: BlockLibrary;
  private readonly textures: TextureSource;
  private readonly cache = new Map<string, ImageBitmap | null>();

  constructor(pack: ResourcePack, library: BlockLibrary, textures: TextureSource) {
    this.pack = pack;
    this.library = library;
    this.textures = textures;
  }

  dispose(): void {
    for (const icon of this.cache.values()) icon?.close();
    this.cache.clear();
  }

  icon(itemKey: string): ImageBitmap | null {
    const key = bareName(itemKey);
    if (this.cache.has(key)) return this.cache.get(key) ?? null;
    const icon = this.render(key);
    this.cache.set(key, icon);
    return icon;
  }

  private render(item: string): ImageBitmap | null {
    const geometry = itemGeometry(this.pack, this.library, item, 'gui');
    if (geometry === null) return null;
    const made = canvas2d(ICON_SIZE, ICON_SIZE);
    if (made === null) return null;
    const [canvas, context] = made;
    const { shape, model } = geometry;
    switch (shape.kind) {
      case 'layers':
        if (!this.drawLayers(context, shape.sprites, item)) return null;
        break;
      case 'quads':
        this.drawModel(context, shape.quads, model.display['gui'] ?? DEFAULT_GUI, item);
        break;
    }
    return canvas.transferToImageBitmap();
  }

  private drawLayers(context: OffscreenCanvasRenderingContext2D, sprites: readonly string[], item: string): boolean {
    let drew = false;
    sprites.forEach((sprite, layer) => {
      const bitmap = this.textures(sprite);
      const shaded = bitmap === null ? null : shadedSprite(bitmap, itemTint(item, layer));
      if (shaded === null) return;
      context.drawImage(shaded, 0, 0, shaded.width, shaded.height, 0, 0, ICON_SIZE, ICON_SIZE);
      drew = true;
    });
    return drew;
  }

  private drawModel(context: OffscreenCanvasRenderingContext2D, quads: readonly BakedQuad[], display: DisplayTransform, item: string): void {
    const rotation = multiply(multiply(rotationX(display.rotation[0]), rotationY(display.rotation[1])), rotationZ(display.rotation[2]));
    const projected: Projected[] = [];
    for (const quad of quads) {
      const points: [number, number][] = [];
      let depth = 0;
      for (let vertex = 0; vertex < 4; vertex++) {
        const local: [number, number, number] = [
          ((quad.positions[vertex * 3] ?? 0) - 0.5) * 16 * display.scale[0],
          ((quad.positions[vertex * 3 + 1] ?? 0) - 0.5) * 16 * display.scale[1],
          ((quad.positions[vertex * 3 + 2] ?? 0) - 0.5) * 16 * display.scale[2],
        ];
        const turned = apply(rotation, local);
        const world: [number, number, number] = [turned[0] + display.translation[0], turned[1] + display.translation[1], turned[2] + display.translation[2]];
        points.push([(8 + world[0]) * SCALE, (8 - world[1]) * SCALE]);
        depth += world[2];
      }
      if (apply(rotation, DIRECTION_VECTORS[quad.direction])[2] <= 0) continue;
      projected.push({ points, depth: depth / 4, quad });
    }
    projected.sort((left, right) => left.depth - right.depth);
    for (const face of projected) this.drawFace(context, face, item);
  }

  private drawFace(context: OffscreenCanvasRenderingContext2D, face: Projected, item: string): void {
    const bitmap = this.textures(face.quad.sprite);
    if (bitmap === null) return;
    const shade = face.quad.shadeDirection === 'up' ? 1 : FACE_SHADE[face.quad.direction];
    const sprite = shadedSprite(bitmap, scaleColor(itemTint(item, face.quad.tintindex), shade));
    if (sprite === null) return;
    const uv = (index: number): [number, number] => [(face.quad.uvs[index * 2] ?? 0) * sprite.width, (face.quad.uvs[index * 2 + 1] ?? 0) * sprite.height];
    const [u0, v0] = uv(0);
    const [u1, v1] = uv(1);
    const [u2, v2] = uv(2);
    const [p0, p1, p2] = face.points;
    if (p0 === undefined || p1 === undefined || p2 === undefined) return;
    const du1 = u1 - u0;
    const dv1 = v1 - v0;
    const du2 = u2 - u0;
    const dv2 = v2 - v0;
    const determinant = du1 * dv2 - du2 * dv1;
    if (Math.abs(determinant) < 1e-9) return;
    const dx1 = p1[0] - p0[0];
    const dy1 = p1[1] - p0[1];
    const dx2 = p2[0] - p0[0];
    const dy2 = p2[1] - p0[1];
    const a = (dx1 * dv2 - dx2 * dv1) / determinant;
    const c = (dx2 * du1 - dx1 * du2) / determinant;
    const b = (dy1 * dv2 - dy2 * dv1) / determinant;
    const d = (dy2 * du1 - dy1 * du2) / determinant;
    const e = p0[0] - a * u0 - c * v0;
    const f = p0[1] - b * u0 - d * v0;
    context.save();
    context.beginPath();
    face.points.forEach((point, index) => {
      if (index === 0) context.moveTo(point[0], point[1]);
      else context.lineTo(point[0], point[1]);
    });
    context.closePath();
    context.clip();
    context.setTransform(a, b, c, d, e, f);
    context.drawImage(sprite, 0, 0);
    context.restore();
  }
}
