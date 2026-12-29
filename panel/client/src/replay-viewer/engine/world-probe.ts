import type { ReplaySection } from '../format/replay-model.ts';
import { SparseBlockMap, biomeCell, blockSectionKey, localIndex, sectionKey } from '../format/world-layout.ts';
import { SECTION_BIT_BYTES, collisionBit } from '../render/world/collision-bits.ts';
import { MAX_LIGHT, sectionLight } from '../render/world/packed-light.ts';

interface ProbeSection {
  readonly skyLight: Uint8Array | null;
  readonly blockLight: Uint8Array | null;
  readonly biomes: Uint32Array | null;
}

interface CollisionSection {
  readonly bits: Uint8Array;
  readonly offset: number;
}

export class WorldProbe {
  private readonly defaultSky: number;
  private readonly sections = new Map<number, ProbeSection>();
  private readonly collision = new Map<number, CollisionSection>();
  private readonly overrides = new SparseBlockMap<boolean>();

  constructor(hasSkyLight: boolean, sections: readonly ReplaySection[]) {
    this.defaultSky = hasSkyLight ? MAX_LIGHT : 0;
    for (const section of sections) {
      if (section.skyLight === null && section.blockLight === null && section.biomes === null) continue;
      this.sections.set(sectionKey(section.x, section.y, section.z), { skyLight: section.skyLight, blockLight: section.blockLight, biomes: section.biomes });
    }
  }

  acceptCollision(keys: Float64Array, bits: Uint8Array): void {
    keys.forEach((key, index) => {
      this.collision.set(key, { bits, offset: index * SECTION_BIT_BYTES });
    });
  }

  setSolid(x: number, y: number, z: number, solid: boolean): void {
    this.overrides.set(x, y, z, solid);
  }

  solid(x: number, y: number, z: number): boolean {
    const override = this.overrides.get(x, y, z);
    if (override !== undefined) return override;
    const section = this.collision.get(blockSectionKey(x, y, z));
    return section !== undefined && collisionBit(section.bits, section.offset, localIndex(x, y, z));
  }

  light(x: number, y: number, z: number): number {
    return sectionLight(this.sections.get(blockSectionKey(x, y, z)), this.defaultSky, localIndex(x, y, z));
  }

  biome(x: number, y: number, z: number): number {
    const biomes = this.sections.get(blockSectionKey(x, y, z))?.biomes ?? null;
    return biomes === null ? -1 : biomes[biomeCell(x, y, z)] ?? -1;
  }
}
