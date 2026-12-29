import type { PoseName } from '../../format/replay-model.ts';

export interface BodyTransform {
  readonly tilt: number;
  readonly back: number;
  readonly up: number;
}

const LYING_TILT = 90;
const SWIMMING_BACK = 1;
const SWIMMING_UP = 0.3;

export function bodyTransform(pose: PoseName, pitch: number, swimming: boolean): BodyTransform | null {
  switch (pose) {
    case 'fall_flying':
    case 'spin_attack':
      return { tilt: LYING_TILT + pitch, back: 0, up: 0 };
    case 'swimming':
      return { tilt: swimming ? LYING_TILT + pitch : LYING_TILT, back: SWIMMING_BACK, up: SWIMMING_UP };
    case 'standing':
    case 'sleeping':
    case 'crouching':
    case 'long_jumping':
    case 'dying':
    case 'sitting':
      return null;
  }
}
