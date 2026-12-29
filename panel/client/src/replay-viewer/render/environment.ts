import { type Biome, DEFAULT_SKY_COLOR, END_FOG_COLOR, NETHER_FOG_COLOR, OVERWORLD_FOG_COLOR } from './world/biomes.ts';
import { type DayState, scaleColor, skyBrightness } from './lighting.ts';
import { SECTION_BLOCKS_PER_AXIS } from '../format/replay-limits.ts';

export interface EnvironmentInput {
  readonly dimension: string;
  readonly biome: Biome;
  readonly radius: number;
  readonly day: DayState;
  readonly legacy: boolean;
  readonly fullBright: boolean;
}

export interface Environment {
  readonly fogColor: number;
  readonly fogNear: number;
  readonly fogFar: number;
  readonly skyTop: number;
  readonly skyHorizon: number;
  readonly depthFog: boolean;
  readonly squareEdge: number | null;
}

const MAX_FOG_CHUNKS = 32;
const LEGACY_TOP_BLEND = 0.12;
const LEGACY_HORIZON_BLEND = 0.25;
const LEGACY_FOG_START = 1.5;
const LEGACY_FOG_END = 2;

function mix(from: number, to: number, amount: number): number {
  const channel = (shift: number): number => {
    const start = (from >> shift) & 255;
    const end = (to >> shift) & 255;
    return Math.min(255, Math.max(0, Math.round(start + (end - start) * amount)));
  };
  return (channel(16) << 16) | (channel(8) << 8) | channel(0);
}

export function environment(input: EnvironmentInput): Environment {
  if (input.dimension.endsWith('the_nether')) {
    const fog = input.biome.fogColor ?? NETHER_FOG_COLOR;
    return { fogColor: fog, fogNear: input.radius * 0.05, fogFar: Math.min(input.radius, 192) * 0.5, skyTop: fog, skyHorizon: fog, depthFog: false, squareEdge: null };
  }
  if (input.dimension.endsWith('the_end')) {
    return { fogColor: END_FOG_COLOR, fogNear: input.radius * 0.75, fogFar: input.radius, skyTop: END_FOG_COLOR, skyHorizon: END_FOG_COLOR, depthFog: false, squareEdge: null };
  }
  const chunks = Math.min(MAX_FOG_CHUNKS, input.radius / SECTION_BLOCKS_PER_AXIS);
  const blend = 1 - Math.pow(0.25 + 0.75 * chunks / MAX_FOG_CHUNKS, 0.25);
  const base = mix(input.biome.fogColor ?? OVERWORLD_FOG_COLOR, input.biome.skyColor ?? DEFAULT_SKY_COLOR, blend);
  const brightness = input.fullBright ? 1 : Math.max(0.05, skyBrightness(input.day));
  const fogColor = scaleColor(base, brightness);
  if (input.legacy) {
    return {
      fogColor,
      fogNear: input.radius * LEGACY_FOG_START,
      fogFar: input.radius * LEGACY_FOG_END,
      skyTop: scaleColor(mix(base, input.biome.skyColor ?? DEFAULT_SKY_COLOR, LEGACY_TOP_BLEND), brightness),
      skyHorizon: scaleColor(mix(base, OVERWORLD_FOG_COLOR, LEGACY_HORIZON_BLEND), brightness),
      depthFog: true,
      squareEdge: Math.max(2, Math.floor(input.radius / SECTION_BLOCKS_PER_AXIS)),
    };
  }
  return {
    fogColor,
    fogNear: input.radius - Math.min(64, Math.max(4, input.radius / 10)),
    fogFar: input.radius,
    skyTop: fogColor,
    skyHorizon: fogColor,
    depthFog: false,
    squareEdge: null,
  };
}
