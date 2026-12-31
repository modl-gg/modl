import { angleDelta } from './angles.ts';
import { type EntityPose, EntityTrack, MINECRAFT_PLAYER, SWING_MS, TELEPORT_DISTANCE, TICK_MS } from './replay-timeline.ts';
import { searchTimes } from './timeline.ts';
import type { TrackData } from './timeline-data.ts';

const WALKING_BLOCKS_PER_TICK = 0.05;
const TURN_PER_TICK = 0.3;
const MAX_HEAD_TURN = 50;
const BACKWARDS_FROM = 95;
const SMALLEST_TURN = 0.01;

function walkingYaw(from: EntityPose, to: EntityPose): number | null {
  const dx = to.x - from.x;
  const dz = to.z - from.z;
  const distance = Math.hypot(dx, dz);
  if (distance <= WALKING_BLOCKS_PER_TICK || distance > TELEPORT_DISTANCE) return null;
  const direction = Math.atan2(dz, dx) * 180 / Math.PI - 90;
  return Math.abs(angleDelta(to.headYaw, direction)) > BACKWARDS_FROM ? direction - 180 : direction;
}

function turned(body: number, goal: number, look: number): number {
  const following = body + angleDelta(body, goal) * TURN_PER_TICK;
  const head = angleDelta(following, look);
  return following + head - Math.max(-MAX_HEAD_TURN, Math.min(MAX_HEAD_TURN, head));
}

function activityOf(data: TrackData): Float64Array {
  const moves = data.positionTimes.map((time) => time - data.sampleWindowMs);
  return Float64Array.from([...moves, ...data.positionTimes, ...data.swings, ...data.offhandSwings]).sort();
}

export function withBodyTurns(data: TrackData): TrackData {
  if (data.type !== MINECRAFT_PLAYER) return data;
  const track = new EntityTrack(data);
  const activity = activityOf(data);
  const times: number[] = [];
  const yaws: number[] = [];
  const record = (time: number, yaw: number): void => {
    times.push(time);
    yaws.push(yaw);
  };
  const isSwinging = (time: number): boolean => track.swingProgress(time, false) !== null || track.swingProgress(time, true) !== null;
  const settled = Math.max(data.positionTimes.at(-1) ?? 0, (data.swings.at(-1) ?? 0) + SWING_MS, (data.offhandSwings.at(-1) ?? 0) + SWING_MS) + TICK_MS;

  for (let interval = 0; interval < data.presence.length; interval += 2) {
    const start = data.presence[interval] ?? 0;
    const end = data.presence[interval + 1] ?? start;
    let previous = track.pose(start);
    if (previous === null) continue;
    let body = previous.yaw;
    record(start, body);
    let time = start + TICK_MS;
    while (time < end && time <= settled) {
      const pose = track.pose(time);
      if (pose === null) break;
      const swinging = isSwinging(time);
      const next = turned(body, swinging ? pose.headYaw : walkingYaw(previous, pose) ?? body, pose.headYaw);
      const still = !swinging && previous.x === pose.x && previous.z === pose.z && previous.headYaw === pose.headYaw;
      previous = pose;
      if (Math.abs(next - body) >= SMALLEST_TURN) {
        body = next;
        record(time, body);
      }
      const upcoming = still ? activity[searchTimes(activity, time - TICK_MS) + 1] ?? Infinity : time;
      time += TICK_MS * Math.max(1, Math.floor((upcoming - time) / TICK_MS));
    }
    if (end !== Infinity) record(end, body);
  }
  return { ...data, bodyTimes: Float64Array.from(times), bodyYaws: Float64Array.from(yaws) };
}
