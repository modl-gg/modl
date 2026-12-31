export interface Point {
  readonly x: number;
  readonly y: number;
  readonly z: number;
}

export interface Look {
  readonly yaw: number;
  readonly pitch: number;
}

export interface HandStyle {
  readonly quickness: number;
  readonly damping: number;
  readonly tracking: number;
  readonly fastestTurn: number;
}

export const TICK_SECONDS = 0.05;
const PLAYER_HALF_WIDTH = 0.3;
const PLAYER_HEIGHT = 1.8;
const STEEPEST_PITCH = Math.PI / 2;
const RATE_SMOOTHING = 0.4;

export function wrapAngle(angle: number): number {
  const turns = Math.round(angle / (Math.PI * 2));
  return angle - turns * Math.PI * 2;
}

export function lookAt(eye: Point, target: Point): Look {
  const dx = target.x - eye.x;
  const dz = target.z - eye.z;
  return { yaw: Math.atan2(-dx, -dz), pitch: Math.atan2(target.y - eye.y, Math.hypot(dx, dz)) };
}

function lookDirection({ yaw, pitch }: Look): Point {
  return { x: -Math.sin(yaw) * Math.cos(pitch), y: Math.sin(pitch), z: -Math.cos(yaw) * Math.cos(pitch) };
}

export function lookError(from: Look, to: Look): number {
  return Math.hypot(wrapAngle(to.yaw - from.yaw), to.pitch - from.pitch);
}

export function hitDistance(eye: Point, look: Look, feet: Point): number | null {
  const direction = lookDirection(look);
  const sides = [
    [eye.x, direction.x, feet.x - PLAYER_HALF_WIDTH, feet.x + PLAYER_HALF_WIDTH],
    [eye.y, direction.y, feet.y, feet.y + PLAYER_HEIGHT],
    [eye.z, direction.z, feet.z - PLAYER_HALF_WIDTH, feet.z + PLAYER_HALF_WIDTH],
  ] as const;
  let enter = 0;
  let leave = Infinity;
  for (const [start, step, low, high] of sides) {
    if (step === 0) {
      if (start < low || start > high) return null;
      continue;
    }
    const first = (low - start) / step;
    const second = (high - start) / step;
    enter = Math.max(enter, Math.min(first, second));
    leave = Math.min(leave, Math.max(first, second));
  }
  return enter <= leave ? enter : null;
}

class Joint {
  private rate = 0;
  private wantedRate = 0;
  private lastWanted: number | null = null;
  private readonly style: HandStyle;

  constructor(style: HandStyle) {
    this.style = style;
  }

  step(current: number, wanted: number): number {
    const { quickness, damping, tracking, fastestTurn } = this.style;
    const moved = this.lastWanted === null ? 0 : wrapAngle(wanted - this.lastWanted) / TICK_SECONDS;
    this.lastWanted = wanted;
    this.wantedRate += (moved - this.wantedRate) * RATE_SMOOTHING;
    const pull = quickness ** 2 * wrapAngle(wanted - current);
    const drag = 2 * damping * quickness * (this.rate - tracking * this.wantedRate);
    const next = this.rate + (pull - drag) * TICK_SECONDS;
    this.rate = Math.max(-fastestTurn, Math.min(fastestTurn, next));
    return current + this.rate * TICK_SECONDS;
  }
}

export class Hand {
  private readonly yaw: Joint;
  private readonly pitch: Joint;

  constructor(style: HandStyle) {
    this.yaw = new Joint(style);
    this.pitch = new Joint(style);
  }

  turn(current: Look, wanted: Look): Look {
    const pitch = this.pitch.step(current.pitch, wanted.pitch);
    return { yaw: this.yaw.step(current.yaw, wanted.yaw), pitch: Math.max(-STEEPEST_PITCH, Math.min(STEEPEST_PITCH, pitch)) };
  }
}
