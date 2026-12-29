import { atLeast, type MinecraftVersion } from './minecraft-version.ts';
import type { EntityFlags, EntityMetadataData, PoseName } from './replay-model.ts';

const NO_FLAGS: EntityFlags = { onFire: false, sneaking: false, sprinting: false, swimming: false, invisible: false, glowing: false, gliding: false };

const STANDING_EYES = 1.62;
const CROUCHING_EYES = 1.27;
const OLD_CROUCHING_EYES = 1.54;
const LYING_EYES = 0.4;
const SLEEPING_EYES = 0.2;

export function flagsOf(metadata: EntityMetadataData): EntityFlags {
  return metadata.flags ?? NO_FLAGS;
}

export function poseOf(metadata: EntityMetadataData): PoseName {
  if (metadata.pose !== undefined) return metadata.pose;
  const flags = flagsOf(metadata);
  if (flags.gliding) return 'fall_flying';
  if (flags.swimming) return 'swimming';
  if (flags.sneaking) return 'crouching';
  return 'standing';
}

export function eyeHeight(pose: PoseName, version: MinecraftVersion): number {
  switch (pose) {
    case 'swimming':
    case 'fall_flying':
    case 'spin_attack':
      return LYING_EYES;
    case 'sleeping':
      return SLEEPING_EYES;
    case 'crouching':
      return atLeast(version, '1.14') ? CROUCHING_EYES : OLD_CROUCHING_EYES;
    case 'standing':
    case 'long_jumping':
    case 'dying':
    case 'sitting':
      return STANDING_EYES;
  }
}
