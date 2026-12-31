import type { EffectData, EntityMetadataData, EquipmentSlotName, ItemStackData, PlayerInfoData } from '../format/replay-model.ts';
import type { ReplayMarker } from './replay-player.ts';
import { Timeline, searchTimes } from './timeline.ts';
import { angleDelta } from './angles.ts';
import { riderBodyYaw, seatOffset } from './seats.ts';
import {
  BLOCK_STRIDE,
  type BlockChangeData,
  type ChatEntry,
  type DayCycle,
  type EquipmentState,
  POSITION_ON_GROUND,
  POSITION_STRIDE,
  POSITION_TELEPORT,
  type TargetIdentity,
  type TargetSnapshot,
  type TimelineData,
  type TrackData,
  isTargetEntity,
} from './timeline-data.ts';

export type { ChatEntry, DayCycle, EquipmentState, TargetSnapshot } from './timeline-data.ts';

export interface EntityPose {
  readonly x: number;
  readonly y: number;
  readonly z: number;
  readonly yaw: number;
  readonly pitch: number;
  readonly headYaw: number;
  readonly onGround: boolean;
  readonly speed: number;
  readonly walkDistance: number;
  readonly riding: boolean;
}

interface Position {
  readonly x: number;
  readonly y: number;
  readonly z: number;
}

interface Ride {
  readonly vehicle: number;
  readonly start: number;
  readonly end: number;
}

export interface TimedBlockChange {
  readonly timeMs: number;
  readonly world: number;
  readonly x: number;
  readonly y: number;
  readonly z: number;
  readonly state: number;
  readonly previous: number;
}

export const TICK_MS = 50;
export const TELEPORT_DISTANCE = 8;
export const SWING_MS = 300;
const HURT_MS = 500;
const MAX_RIDE_DEPTH = 8;
const DISMOUNT_HOLD_MS = 1000;
export const MINECRAFT_PLAYER = 'minecraft:player';
export const NOON = 6000;

export const EMPTY_TARGET: TargetSnapshot = {
  health: null,
  maxHealth: null,
  absorption: null,
  food: null,
  saturation: null,
  armor: null,
  xpLevel: null,
  xpProgress: null,
  selectedSlot: null,
  gameMode: null,
  inventory: new Map(),
};

const MENU_ARMOR: readonly (readonly [number, EquipmentSlotName])[] = [[5, 'head'], [6, 'chest'], [7, 'legs'], [8, 'feet'], [45, 'offhand']];

export function lerpAngle(from: number, to: number, t: number): number {
  return from + angleDelta(from, to) * t;
}

function recentProgress(times: Float64Array, time: number, duration: number): number | null {
  const index = searchTimes(times, time);
  if (index < 0) return null;
  const elapsed = time - (times[index] ?? 0);
  return elapsed < duration ? elapsed / duration : null;
}

export class EntityTrack {
  readonly id: number;
  readonly type: string;
  readonly uuid: string | null;
  readonly metadata: Timeline<EntityMetadataData>;
  readonly equipment: Timeline<EquipmentState>;
  readonly effects: Timeline<readonly EffectData[]>;
  readonly vehicle: Timeline<number | null>;
  private readonly sampleWindowMs: number;
  private readonly presence: Float64Array;
  private readonly positionTimes: Float64Array;
  private readonly positions: Float64Array;
  private readonly swings: Float64Array;
  private readonly offhandSwings: Float64Array;
  private readonly bodyTimes: Float64Array;
  private readonly bodyYaws: Float64Array;
  private readonly hurts: Float64Array;
  private readonly deaths: Float64Array;

  constructor(data: TrackData) {
    this.id = data.id;
    this.type = data.type;
    this.uuid = data.uuid;
    this.sampleWindowMs = data.sampleWindowMs;
    this.presence = data.presence;
    this.positionTimes = data.positionTimes;
    this.positions = data.positions;
    this.metadata = new Timeline(data.metadata);
    this.equipment = new Timeline(data.equipment);
    this.effects = new Timeline(data.effects);
    this.vehicle = new Timeline(data.vehicle);
    this.swings = data.swings;
    this.offhandSwings = data.offhandSwings;
    this.bodyTimes = data.bodyTimes;
    this.bodyYaws = data.bodyYaws;
    this.hurts = data.hurts;
    this.deaths = data.deaths;
  }

  present(time: number): boolean {
    const index = searchTimes(this.presence, time);
    return index >= 0 && index % 2 === 0;
  }

  lastStart(time: number): number | null {
    const index = searchTimes(this.presence, time);
    return index < 0 ? null : this.presence[index - (index % 2)] ?? null;
  }

  private column(index: number, offset: number): number {
    return this.positions[index * POSITION_STRIDE + offset] ?? 0;
  }

  private flag(index: number, bit: number): boolean {
    return (this.column(index, 6) & bit) !== 0;
  }

  restingPosition(time: number): Position | null {
    if (this.positionTimes.length === 0) return null;
    const index = Math.max(0, searchTimes(this.positionTimes, time));
    return { x: this.column(index, 0), y: this.column(index, 1), z: this.column(index, 2) };
  }

  lastRide(time: number): Ride | null {
    let index = this.vehicle.indexAt(time);
    if ((this.vehicle.valueAt(index) ?? null) !== null) return null;
    const end = this.vehicle.timeAt(index);
    const vehicle = this.vehicle.valueAt(index - 1) ?? null;
    if (end === undefined || vehicle === null) return null;
    while ((this.vehicle.valueAt(index - 1) ?? null) !== null) index -= 1;
    return { vehicle, start: this.vehicle.timeAt(index) ?? end, end };
  }

  pose(time: number): EntityPose | null {
    const count = this.positionTimes.length;
    if (count === 0) return null;
    const found = searchTimes(this.positionTimes, time);
    const index = Math.max(0, found);
    const distance = this.column(index, 7);
    const resting = (): EntityPose => ({
      x: this.column(index, 0),
      y: this.column(index, 1),
      z: this.column(index, 2),
      yaw: this.bodyYaw(time) ?? this.column(index, 3),
      pitch: this.column(index, 4),
      headYaw: this.column(index, 5),
      onGround: this.flag(index, POSITION_ON_GROUND),
      speed: 0,
      walkDistance: distance,
      riding: false,
    });
    const next = index + 1;
    if (found < 0 || next >= count || this.flag(next, POSITION_TELEPORT)) return resting();
    const nextTime = this.positionTimes[next] ?? 0;
    const span = Math.min(this.sampleWindowMs, Math.max(1, nextTime - (this.positionTimes[index] ?? 0)));
    const elapsed = time - (nextTime - span);
    if (elapsed <= 0) return resting();
    const t = Math.min(1, elapsed / span);
    const dx = this.column(next, 0) - this.column(index, 0);
    const dy = this.column(next, 1) - this.column(index, 1);
    const dz = this.column(next, 2) - this.column(index, 2);
    if (Math.hypot(dx, dy, dz) > TELEPORT_DISTANCE) return resting();
    const horizontal = Math.hypot(dx, dz);
    return {
      x: this.column(index, 0) + dx * t,
      y: this.column(index, 1) + dy * t,
      z: this.column(index, 2) + dz * t,
      yaw: this.bodyYaw(time) ?? lerpAngle(this.column(index, 3), this.column(next, 3), t),
      pitch: this.column(index, 4) + (this.column(next, 4) - this.column(index, 4)) * t,
      headYaw: lerpAngle(this.column(index, 5), this.column(next, 5), t),
      onGround: this.flag(next, POSITION_ON_GROUND),
      speed: horizontal / (span / 1000),
      walkDistance: distance + horizontal * t,
      riding: false,
    };
  }

  private bodyYaw(time: number): number | null {
    const index = Math.max(0, searchTimes(this.bodyTimes, time));
    const yaw = this.bodyYaws[index];
    if (yaw === undefined) return null;
    const nextTime = this.bodyTimes[index + 1];
    const elapsed = nextTime === undefined ? 0 : time - (nextTime - TICK_MS);
    return elapsed <= 0 ? yaw : lerpAngle(yaw, this.bodyYaws[index + 1] ?? yaw, elapsed / TICK_MS);
  }

  swingProgress(time: number, offhand: boolean): number | null {
    return recentProgress(offhand ? this.offhandSwings : this.swings, time, SWING_MS);
  }

  hurtProgress(time: number): number | null {
    return recentProgress(this.hurts, time, HURT_MS);
  }

  deathTime(time: number): number | null {
    const index = searchTimes(this.deaths, time);
    return index >= 0 && index % 2 === 0 ? time - (this.deaths[index] ?? time) : null;
  }
}

function indexTracks<K>(tracks: readonly EntityTrack[], keyOf: (track: EntityTrack) => K | null): Map<K, EntityTrack[]> {
  const index = new Map<K, EntityTrack[]>();
  for (const track of tracks) {
    const key = keyOf(track);
    if (key === null) continue;
    const known = index.get(key);
    if (known === undefined) index.set(key, [track]);
    else known.push(track);
  }
  return index;
}

function trackAt(tracks: readonly EntityTrack[] | undefined, time: number): EntityTrack | null {
  if (tracks === undefined) return null;
  let latest = tracks[0] ?? null;
  let latestStart = -Infinity;
  for (const track of tracks) {
    if (track.present(time)) return track;
    const start = track.lastStart(time);
    if (start !== null && start >= latestStart) {
      latest = track;
      latestStart = start;
    }
  }
  return latest;
}

export class BlockChanges {
  private readonly times: Float64Array;
  private readonly cells: Int32Array;

  constructor(data: BlockChangeData) {
    this.times = data.times;
    this.cells = data.cells;
  }

  get size(): number {
    return this.times.length;
  }

  timeAt(index: number): number {
    return this.times[index] ?? Infinity;
  }

  at(index: number): TimedBlockChange | null {
    if (index < 0 || index >= this.times.length) return null;
    const offset = index * BLOCK_STRIDE;
    const cell = (column: number): number => this.cells[offset + column] ?? 0;
    return { timeMs: this.timeAt(index), world: cell(0), x: cell(1), y: cell(2), z: cell(3), state: cell(4), previous: cell(5) };
  }
}

export class ReplayTimeline {
  readonly durationMs: number;
  readonly tracks: readonly EntityTrack[];
  readonly players = new Map<string, Timeline<PlayerInfoData | null>>();
  readonly target: Timeline<TargetSnapshot>;
  readonly chat: readonly ChatEntry[];
  readonly blocks: BlockChanges;
  readonly worlds: Timeline<number>;
  readonly day: Timeline<DayCycle>;
  readonly markers: readonly ReplayMarker[];
  private readonly identity: TargetIdentity;
  private readonly tracksById: ReadonlyMap<number, readonly EntityTrack[]>;
  private readonly playerTracks: ReadonlyMap<string, readonly EntityTrack[]>;
  private equipmentSource: TargetSnapshot | null = null;
  private equipmentOfSource: EquipmentState = {};

  constructor(data: TimelineData) {
    this.durationMs = data.durationMs;
    this.identity = { targetEntityId: data.targetEntityId, targetUuid: data.targetUuid, targetName: data.targetName };
    this.tracks = data.tracks.map((track) => new EntityTrack(track));
    this.tracksById = indexTracks(this.tracks, (track) => track.id);
    this.playerTracks = indexTracks(this.tracks, (track) => (track.type === MINECRAFT_PLAYER ? track.uuid : null));
    for (const [uuid, timeline] of data.players) this.players.set(uuid, new Timeline(timeline));
    this.target = new Timeline(data.target);
    this.chat = data.chat;
    this.blocks = new BlockChanges(data.blocks);
    this.worlds = new Timeline(data.worlds);
    this.day = new Timeline(data.day);
    this.markers = data.markers;
  }

  entity(id: number, time: number): EntityTrack | null {
    return trackAt(this.tracksById.get(id), time);
  }

  has(id: number): boolean {
    return this.tracksById.has(id);
  }

  playerUuids(): Iterable<string> {
    return this.playerTracks.keys();
  }

  playerTrack(uuid: string, time: number): EntityTrack | null {
    return trackAt(this.playerTracks.get(uuid), time);
  }

  isTarget(entityId: number, uuid: string | null): boolean {
    return isTargetEntity(this.identity, entityId, uuid);
  }

  entityPose(track: EntityTrack, time: number): EntityPose | null {
    const own = track.pose(time);
    if (own === null) return null;
    const vehicleId = track.vehicle.at(time) ?? null;
    const seat = this.seatPosition(track, vehicleId, time, true);
    if (seat !== null) return { ...own, ...seat, yaw: this.riderYaw(track, own, vehicleId, time), onGround: false, speed: 0, riding: true };
    const left = this.dismountPosition(track, time);
    return left === null ? own : { ...own, ...left, onGround: false, speed: 0 };
  }

  private riderYaw(rider: EntityTrack, own: EntityPose, vehicleId: number | null, time: number): number {
    const vehicle = vehicleId === null || rider.type !== MINECRAFT_PLAYER ? null : this.entity(vehicleId, time);
    const pose = vehicle?.pose(time) ?? null;
    return vehicle === null || pose === null ? own.yaw : riderBodyYaw(vehicle.type, pose.yaw, own.yaw, own.headYaw);
  }

  private seatPosition(rider: EntityTrack, firstVehicle: number | null, time: number, presentOnly: boolean): Position | null {
    if (firstVehicle === null) return null;
    const visited = new Set<number>([rider.id]);
    let position: Position | null = null;
    let height = 0;
    let seated = rider;
    let vehicleId: number | null = firstVehicle;
    while (vehicleId !== null && visited.size <= MAX_RIDE_DEPTH && !visited.has(vehicleId)) {
      const vehicle = this.entity(vehicleId, time);
      if (vehicle === null || (presentOnly && !vehicle.present(time))) break;
      const pose = vehicle.pose(time);
      if (pose === null) break;
      height += seatOffset(vehicle.type, seated.type);
      position = { x: pose.x, y: pose.y + height, z: pose.z };
      visited.add(vehicleId);
      seated = vehicle;
      vehicleId = vehicle.vehicle.at(time) ?? null;
    }
    return position;
  }

  private dismountPosition(track: EntityTrack, time: number): Position | null {
    const ride = track.lastRide(time);
    if (ride === null || time >= ride.end + DISMOUNT_HOLD_MS) return null;
    const mounted = track.restingPosition(ride.start);
    const resting = track.restingPosition(time);
    if (mounted === null || resting === null) return null;
    if (mounted.x !== resting.x || mounted.y !== resting.y || mounted.z !== resting.z) return null;
    return this.seatPosition(track, ride.vehicle, ride.end, false);
  }

  worldAt(time: number): number {
    return this.worlds.at(time) ?? this.worlds.valueAt(0) ?? 0;
  }

  dayAt(time: number): DayCycle {
    return this.day.at(time) ?? { timeOfDay: NOON, rain: 0, thunder: 0 };
  }

  targetAt(time: number): TargetSnapshot {
    return this.target.at(time) ?? EMPTY_TARGET;
  }

  playerInfo(uuid: string, time: number): PlayerInfoData | null {
    const timeline = this.players.get(uuid);
    if (timeline === undefined) return null;
    return timeline.at(time) ?? timeline.valueAt(0) ?? null;
  }

  playerName(uuid: string, time: number): string | null {
    const recorded = this.playerInfo(uuid, time)?.name ?? '';
    if (recorded !== '') return recorded;
    return uuid === this.identity.targetUuid ? this.identity.targetName : null;
  }

  targetEquipment(time: number): EquipmentState {
    const snapshot = this.targetAt(time);
    if (snapshot !== this.equipmentSource) {
      this.equipmentSource = snapshot;
      this.equipmentOfSource = equipmentOf(snapshot);
    }
    return this.equipmentOfSource;
  }
}

function equipmentOf(snapshot: TargetSnapshot): EquipmentState {
  const equipment: Partial<Record<EquipmentSlotName, ItemStackData | null>> = {};
  for (const [slot, name] of MENU_ARMOR) equipment[name] = snapshot.inventory.get(slot) ?? null;
  const selected = snapshot.selectedSlot;
  if (selected !== null) equipment.mainhand = snapshot.inventory.get(36 + selected) ?? null;
  return equipment;
}
