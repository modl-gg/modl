import { wrapAngle } from "../../lib/duel/aim";
import type { ParsedReplay } from "../../scenarios/replay/replay-file";

const FIXED_POINT = 4096;
const DEGREES = 180 / Math.PI;

export interface Sample {
  readonly timeMs: number;
  readonly x: number;
  readonly y: number;
  readonly z: number;
  readonly yaw: number;
  readonly pitch: number;
}

export interface FighterTrack {
  readonly entityId: number;
  readonly name: string;
  readonly samples: readonly Sample[];
  readonly hurts: readonly number[];
  readonly diedAt: number | null;
}

interface OpenTrack {
  entityId: number;
  name: string;
  samples: Sample[];
  hurts: number[];
  diedAt: number | null;
}

function fixed(value: bigint | number): number {
  return Number(value) / FIXED_POINT;
}

export function fighterTracks(replay: ParsedReplay): FighterTrack[] {
  const names = new Map(replay.keyframes.flatMap(({ players }) => players.map(({ uuid, name }) => [uuid, name] as const)));
  const tracks = new Map<number, OpenTrack>();
  for (const { timeMs, entities } of replay.keyframes) {
    for (const { entityId, uuid, position, headYaw, pitch } of entities) {
      const name = names.get(uuid);
      if (name === undefined || position === undefined || tracks.has(entityId)) continue;
      const sample = { timeMs, x: fixed(position.x), y: fixed(position.y), z: fixed(position.z), yaw: headYaw, pitch };
      tracks.set(entityId, { entityId, name, samples: [sample], hurts: [], diedAt: null });
    }
  }
  for (const { timeMs, event: { event } } of replay.events) {
    if (event.case !== "entityMove" && event.case !== "entityTeleport" && event.case !== "entityHurt" && event.case !== "entityDeath") continue;
    const track = tracks.get(event.value.entityId);
    const last = track?.samples.at(-1);
    if (track === undefined || last === undefined || timeMs < last.timeMs) continue;
    switch (event.case) {
      case "entityMove": {
        const { dx, dy, dz, yaw, headYaw, pitch } = event.value;
        track.samples.push({ timeMs, x: last.x + fixed(dx), y: last.y + fixed(dy), z: last.z + fixed(dz), yaw: headYaw ?? yaw ?? last.yaw, pitch: pitch ?? last.pitch });
        break;
      }
      case "entityTeleport": {
        const { position, yaw, pitch } = event.value;
        if (position !== undefined) track.samples.push({ timeMs, x: fixed(position.x), y: fixed(position.y), z: fixed(position.z), yaw, pitch });
        break;
      }
      case "entityHurt":
        track.hurts.push(timeMs);
        break;
      case "entityDeath":
        track.diedAt = timeMs;
        break;
    }
  }
  return [...tracks.values()];
}

export function sampleAt(track: FighterTrack, timeMs: number): Sample {
  const next = track.samples.findIndex((sample) => sample.timeMs > timeMs);
  const after = track.samples.at(next === -1 ? -1 : next);
  const before = next === -1 ? after : track.samples[Math.max(0, next - 1)];
  if (before === undefined || after === undefined) throw new Error(`${track.name} has no recorded position`);
  const share = after.timeMs === before.timeMs ? 0 : Math.max(0, Math.min(1, (timeMs - before.timeMs) / (after.timeMs - before.timeMs)));
  const mix = (from: number, to: number): number => from + (to - from) * share;
  return { timeMs, x: mix(before.x, after.x), y: mix(before.y, after.y), z: mix(before.z, after.z), yaw: before.yaw + wrapAngle((after.yaw - before.yaw) / DEGREES) * DEGREES * share, pitch: mix(before.pitch, after.pitch) };
}
