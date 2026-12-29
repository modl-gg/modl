import { Group, type RawShaderMaterial } from 'three';
import { disposeGeometries } from '../dispose-tree.ts';
import type { BlockState } from '../../format/block-state.ts';
import type { SharedUniforms } from '../world-materials.ts';
import { createEntityMaterial, setEntityLight } from './entity-material.ts';
import type { EntityTextures, LoadedTexture } from './entity-textures.ts';
import { type ModelDef, buildModel, part } from './model-parts.ts';
import type { LightProbe } from './entity-renderer.ts';
import { CHEST_CUBES, type ChestKind, chestSkin, chestTexture } from './block-entity-states.ts';
import { packedBlock, packedSky } from '../world/packed-light.ts';

const FACING_ANGLE: ReadonlyMap<string, number> = new Map([['south', 0], ['west', 90], ['north', 180], ['east', 270]]);

function chestModel(kind: ChestKind): ModelDef {
  return { parts: [part('chest', [0, 0, 0], CHEST_CUBES[kind])] };
}

function chestKind(state: BlockState): ChestKind {
  const type = state.properties['type'];
  return type === 'left' || type === 'right' ? type : 'single';
}

interface Placed {
  readonly key: string;
  readonly object: Group;
  readonly material: RawShaderMaterial;
}

export class BlockEntities {
  readonly group = new Group();
  private readonly textures: EntityTextures;
  private readonly uniforms: SharedUniforms;
  private readonly probe: LightProbe;
  private readonly placed = new Map<string, Placed>();
  private readonly wanted = new Map<string, string>();
  onChange: () => void = () => undefined;

  constructor(textures: EntityTextures, uniforms: SharedUniforms, probe: LightProbe) {
    this.textures = textures;
    this.uniforms = uniforms;
    this.probe = probe;
  }

  set(x: number, y: number, z: number, state: BlockState | null): void {
    const position = `${String(x)},${String(y)},${String(z)}`;
    const existing = this.placed.get(position);
    const base = state === null ? null : chestTexture(state);
    const key = state !== null && base !== null ? `${state.name}|${chestKind(state)}|${state.properties['facing'] ?? 'north'}` : '';
    if (base !== null) this.wanted.set(position, key);
    else this.wanted.delete(position);
    if (existing?.key === key) return;
    if (existing !== undefined) this.remove(position, existing);
    if (state === null || base === null) return;
    const skin = chestSkin(base, chestKind(state), (path) => this.textures.has(path));
    if (skin === null) return;
    void this.textures.request(skin.path).then((texture) => {
      if (texture === null || this.wanted.get(position) !== key || this.placed.has(position)) return;
      this.place(position, key, x, y, z, state, skin.model, texture);
      this.onChange();
    }, () => undefined);
  }

  private place(position: string, key: string, x: number, y: number, z: number, state: BlockState, kind: ChestKind, texture: LoadedTexture): void {
    const material = createEntityMaterial(this.uniforms, texture.texture);
    const model = buildModel(chestModel(kind), material, texture.width, texture.height);
    const unflip = new Group();
    unflip.rotation.x = Math.PI;
    unflip.position.y = 1.5;
    unflip.add(model.root);
    const centered = new Group();
    centered.position.set(-0.5, -0.5, -0.5);
    centered.add(unflip);
    const object = new Group();
    object.position.set(x + 0.5, y + 0.5, z + 0.5);
    object.rotation.y = -(FACING_ANGLE.get(state.properties['facing'] ?? 'south') ?? 0) * Math.PI / 180;
    object.add(centered);
    const light = this.probe(x + 0.5, y + 0.5, z + 0.5);
    setEntityLight(material, packedSky(light), packedBlock(light));
    this.group.add(object);
    this.placed.set(position, { key, object, material });
  }

  private remove(position: string, placed: Placed): void {
    placed.object.removeFromParent();
    placed.material.dispose();
    disposeGeometries(placed.object);
    this.placed.delete(position);
  }

  clear(): void {
    this.wanted.clear();
    for (const [position, placed] of [...this.placed]) this.remove(position, placed);
  }

  dispose(): void {
    this.clear();
  }
}
