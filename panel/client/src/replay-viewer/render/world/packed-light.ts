import { nibble } from '../../format/world-layout.ts';

const LIGHT_BITS = 4;
const LIGHT_MASK = (1 << LIGHT_BITS) - 1;

export const MAX_LIGHT = LIGHT_MASK;

export interface LitSection {
  readonly skyLight: Uint8Array | null;
  readonly blockLight: Uint8Array | null;
}

export function packLight(sky: number, block: number): number {
  return (sky << LIGHT_BITS) | block;
}

export function packedSky(light: number): number {
  return light >> LIGHT_BITS;
}

export function packedBlock(light: number): number {
  return light & LIGHT_MASK;
}

export function sectionLight(section: LitSection | undefined, defaultSky: number, index: number): number {
  if (section === undefined) return packLight(defaultSky, 0);
  const sky = section.skyLight === null ? defaultSky : nibble(section.skyLight, index);
  const block = section.blockLight === null ? 0 : nibble(section.blockLight, index);
  return packLight(sky, block);
}
