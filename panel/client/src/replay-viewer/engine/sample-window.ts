import { bareName } from '../format/ids.ts';

const FIRST_VERSION_WITH_EVERY_TARGET_MOVE = 5;
const TARGET_WINDOW_MS = 100;
const DEFAULT_WINDOW_MS = 200;
const SLOW_WINDOW_MS = 1000;

const SLOWLY_TRACKED_TYPES: ReadonlySet<string> = new Set([
  'item', 'arrow', 'spectral_arrow', 'trident', 'experience_orb', 'falling_block', 'tnt', 'fishing_bobber',
  'snowball', 'egg', 'ender_pearl', 'experience_bottle', 'potion', 'splash_potion', 'lingering_potion', 'eye_of_ender', 'firework_rocket',
  'fireball', 'small_fireball', 'dragon_fireball', 'wither_skull', 'shulker_bullet', 'llama_spit', 'wind_charge', 'breeze_wind_charge',
]);

export function sampleWindowMs(type: string, isTarget: boolean, formatVersion: number): number {
  if (isTarget && formatVersion >= FIRST_VERSION_WITH_EVERY_TARGET_MOVE) return TARGET_WINDOW_MS;
  return SLOWLY_TRACKED_TYPES.has(bareName(type)) ? SLOW_WINDOW_MS : DEFAULT_WINDOW_MS;
}
