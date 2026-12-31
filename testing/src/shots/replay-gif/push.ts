import type { Clip } from "./camera";
import { sampleAt, type FighterTrack } from "./track";

const PUSH_WINDOW_MS = 600;
const STEP_MS = 50;
const SHORTEST_PUSH = 0.5;
const LOWEST_LIFT = 0.2;
const DEATH_FOLLOWS_WITHIN_MS = 150;

export interface Push {
  readonly timeMs: number;
  readonly victim: string;
  readonly back: number;
  readonly lift: number;
}

function pushOf(victim: FighterTrack, attacker: FighterTrack, hurtMs: number): Push {
  const start = sampleAt(victim, hurtMs);
  const from = sampleAt(attacker, hurtMs);
  const apart = Math.hypot(start.x - from.x, start.z - from.z) || 1;
  const away = { x: (start.x - from.x) / apart, z: (start.z - from.z) / apart };
  let back = 0;
  let lift = 0;
  for (let timeMs = hurtMs; timeMs <= hurtMs + PUSH_WINDOW_MS; timeMs += STEP_MS) {
    const { x, y, z } = sampleAt(victim, timeMs);
    back = Math.max(back, (x - start.x) * away.x + (z - start.z) * away.z);
    lift = Math.max(lift, y - start.y);
  }
  return { timeMs: hurtMs, victim: victim.name, back, lift };
}

function killed({ diedAt }: FighterTrack, hurtMs: number): boolean {
  return diedAt !== null && Math.abs(diedAt - hurtMs) <= DEATH_FOLLOWS_WITHIN_MS;
}

export function pushes(tracks: readonly FighterTrack[], { startMs, endMs }: Clip): Push[] {
  return tracks.flatMap((victim) => {
    const attacker = tracks.find((track) => track !== victim);
    if (attacker === undefined) return [];
    const survived = victim.hurts.filter((hurtMs) => hurtMs >= startMs && hurtMs <= endMs && !killed(victim, hurtMs));
    return survived.map((hurtMs) => pushOf(victim, attacker, hurtMs));
  });
}

export function requireKnockback(felt: readonly Push[]): void {
  if (felt.some(({ back, lift }) => back >= SHORTEST_PUSH && lift >= LOWEST_LIFT)) return;
  throw new Error(`no hit pushed anyone back: ${JSON.stringify(felt)}`);
}

export function everyHitPushes(felt: readonly Push[]): boolean {
  return felt.every(({ back }) => back >= SHORTEST_PUSH);
}
