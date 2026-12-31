import type {
  EffectData,
  EntityMetadataData,
  EntitySnapshotData,
  EquipmentData,
  EquipmentSlotName,
  ItemStackData,
  KeyframeData,
  ParsedReplay,
  PlayerInfoData,
  ReplayEventData,
  ReplayHeader,
} from '../format/replay-model.ts';
import { SparseBlockMap } from '../format/world-layout.ts';
import type { MarkerKind, ReplayMarker } from './replay-player.ts';
import { withBodyTurns } from './body-turns.ts';
import { EMPTY_TARGET, NOON, TELEPORT_DISTANCE } from './replay-timeline.ts';
import { sampleWindowMs } from './sample-window.ts';
import { TimelineBuilder, type TimelineSeries } from './timeline.ts';
import {
  type ChatEntry,
  type DayCycle,
  type EquipmentState,
  POSITION_ON_GROUND,
  POSITION_STRIDE,
  POSITION_TELEPORT,
  type TargetSnapshot,
  type TimelineData,
  type TrackData,
  isTargetEntity,
} from './timeline-data.ts';

export type InitialState = (world: number, x: number, y: number, z: number) => number;

interface PositionSample {
  readonly x: number;
  readonly y: number;
  readonly z: number;
  readonly yaw: number;
  readonly pitch: number;
  readonly headYaw: number;
  readonly onGround: boolean;
  readonly teleport: boolean;
}

const MAX_MARKERS_PER_KIND = 600;
const SWING_REPEAT_MS = 175;

function dayTime(recorded: number): number {
  if (!Number.isFinite(recorded) || recorded === -1) return NOON;
  return Math.abs(recorded);
}

function mergeMetadata(previous: EntityMetadataData | undefined, update: EntityMetadataData): EntityMetadataData {
  return { ...(previous ?? {}), ...update };
}

function mergeEquipment(previous: EquipmentState | undefined, updates: readonly EquipmentData[]): EquipmentState {
  const next: Partial<Record<EquipmentSlotName, ItemStackData | null>> = { ...(previous ?? {}) };
  for (const update of updates) next[update.slot] = update.item;
  return next;
}

class TrackBuilder {
  readonly id: number;
  readonly type: string;
  readonly uuid: string | null;
  private readonly sampleWindowMs: number;
  readonly metadata = new TimelineBuilder<EntityMetadataData>();
  readonly equipment = new TimelineBuilder<EquipmentState>();
  readonly effects = new TimelineBuilder<readonly EffectData[]>();
  readonly vehicle = new TimelineBuilder<number | null>();
  private readonly swings: number[] = [];
  private readonly offhandSwings: number[] = [];
  private lastSwing = -Infinity;
  readonly hurts: number[] = [];
  private readonly deaths: number[] = [];
  private readonly presence: number[] = [];
  private readonly positionTimes: number[] = [];
  private readonly positions: number[] = [];

  constructor(entity: EntitySnapshotData, windowMs: number) {
    this.id = entity.entityId;
    this.type = entity.type;
    this.uuid = entity.uuid;
    this.sampleWindowMs = windowMs;
  }

  describes(entity: EntitySnapshotData): boolean {
    return this.type === entity.type && (this.uuid === null || entity.uuid === null || this.uuid === entity.uuid);
  }

  isOpen(): boolean {
    return this.presence.at(-1) === Infinity;
  }

  open(time: number): void {
    if (this.isOpen()) return;
    this.presence.push(time, Infinity);
    this.revive(time);
  }

  swing(time: number, offhand: boolean): void {
    if (time - this.lastSwing < SWING_REPEAT_MS) return;
    this.lastSwing = time;
    (offhand ? this.offhandSwings : this.swings).push(time);
  }

  die(time: number): void {
    if (!this.isDead()) this.deaths.push(time, Infinity);
  }

  revive(time: number): void {
    if (this.isDead()) this.deaths[this.deaths.length - 1] = time;
  }

  private isDead(): boolean {
    return this.deaths.at(-1) === Infinity;
  }

  close(time: number): void {
    if (this.isOpen()) this.presence[this.presence.length - 1] = time;
  }

  get positionCount(): number {
    return this.positionTimes.length;
  }

  lastPosition(): PositionSample | undefined {
    const count = this.positionTimes.length;
    if (count === 0) return undefined;
    const offset = (count - 1) * POSITION_STRIDE;
    const value = (column: number): number => this.positions[offset + column] ?? 0;
    const flags = value(6);
    return {
      x: value(0),
      y: value(1),
      z: value(2),
      yaw: value(3),
      pitch: value(4),
      headYaw: value(5),
      onGround: (flags & POSITION_ON_GROUND) !== 0,
      teleport: (flags & POSITION_TELEPORT) !== 0,
    };
  }

  addPosition(time: number, sample: PositionSample): void {
    const count = this.positionTimes.length;
    const previous = this.lastPosition();
    const travelled = previous === undefined || sample.teleport ? 0 : Math.hypot(sample.x - previous.x, sample.z - previous.z);
    const total = (count === 0 ? 0 : this.positions[(count - 1) * POSITION_STRIDE + 7] ?? 0) + travelled;
    const flags = (sample.onGround ? POSITION_ON_GROUND : 0) | (sample.teleport ? POSITION_TELEPORT : 0);
    const row = [sample.x, sample.y, sample.z, sample.yaw, sample.pitch, sample.headYaw, flags, total];
    if (count > 0 && this.positionTimes[count - 1] === time) {
      this.positions.splice((count - 1) * POSITION_STRIDE, POSITION_STRIDE, ...row);
      return;
    }
    this.positionTimes.push(time);
    this.positions.push(...row);
  }

  build(): TrackData {
    return withBodyTurns({
      id: this.id,
      type: this.type,
      uuid: this.uuid,
      sampleWindowMs: this.sampleWindowMs,
      presence: Float64Array.from(this.presence),
      positionTimes: Float64Array.from(this.positionTimes),
      positions: Float64Array.from(this.positions),
      metadata: this.metadata.build(),
      equipment: this.equipment.build(),
      effects: this.effects.build(),
      vehicle: this.vehicle.build(),
      swings: Float64Array.from(this.swings),
      offhandSwings: Float64Array.from(this.offhandSwings),
      bodyTimes: new Float64Array(),
      bodyYaws: new Float64Array(),
      hurts: Float64Array.from(this.hurts),
      deaths: Float64Array.from(this.deaths),
    });
  }
}

class MarkerSet {
  private readonly bucketMs: number;
  private readonly seen = new Set<string>();
  readonly markers: ReplayMarker[] = [];

  constructor(durationMs: number) {
    this.bucketMs = Math.max(1, durationMs / MAX_MARKERS_PER_KIND);
  }

  add(timeMs: number, kind: MarkerKind): void {
    const key = `${kind}:${String(Math.floor(timeMs / this.bucketMs))}`;
    if (this.seen.has(key)) return;
    this.seen.add(key);
    this.markers.push({ timeMs, kind });
  }

  sorted(): ReplayMarker[] {
    return this.markers.sort((left, right) => left.timeMs - right.timeMs);
  }
}

class TimelineAssembler {
  private readonly header: ReplayHeader;
  private readonly durationMs: number;
  private readonly tracks: TrackBuilder[] = [];
  private readonly current = new Map<number, TrackBuilder>();
  private readonly riders = new Map<number, Set<TrackBuilder>>();
  private targetTrack: TrackBuilder | null = null;
  private readonly players = new Map<string, TimelineBuilder<PlayerInfoData | null>>();
  private readonly target = new TimelineBuilder<TargetSnapshot>();
  private readonly chat: ChatEntry[] = [];
  private readonly blockTimes: number[] = [];
  private readonly blockCells: number[] = [];
  private readonly worlds = new TimelineBuilder<number>();
  private readonly day = new TimelineBuilder<DayCycle>();
  private readonly markers: MarkerSet;
  private readonly overlay = new Map<number, SparseBlockMap<number>>();
  private readonly initialState: InitialState;

  constructor(header: ReplayHeader, initialWorld: number, initialState: InitialState) {
    this.header = header;
    this.durationMs = Math.max(1, header.durationMs);
    this.initialState = initialState;
    this.markers = new MarkerSet(this.durationMs);
    this.worlds.push(0, initialWorld);
    this.day.push(0, { timeOfDay: NOON, rain: 0, thunder: 0 });
    this.target.push(0, EMPTY_TARGET);
  }

  private track(time: number, entity: EntitySnapshotData): TrackBuilder {
    const current = this.current.get(entity.entityId);
    if (current?.describes(entity) === true) return current;
    current?.close(time);
    return this.startTrack(time, entity);
  }

  private startTrack(time: number, entity: EntitySnapshotData): TrackBuilder {
    const target = isTargetEntity(this.header, entity.entityId, entity.uuid);
    const track = new TrackBuilder(entity, sampleWindowMs(entity.type, target, this.header.formatVersion));
    this.tracks.push(track);
    this.current.set(entity.entityId, track);
    if (target) {
      this.targetTrack?.close(time);
      this.targetTrack = track;
    }
    return track;
  }

  private snapshot(time: number, entity: EntitySnapshotData, full: boolean): void {
    const track = this.track(time, entity);
    track.open(time);
    track.addPosition(time, { x: entity.x, y: entity.y, z: entity.z, yaw: entity.yaw, pitch: entity.pitch, headYaw: entity.headYaw, onGround: entity.onGround, teleport: full });
    track.metadata.push(time, mergeMetadata(full ? undefined : track.metadata.last(), entity.metadata));
    track.equipment.push(time, mergeEquipment(undefined, entity.equipment));
    track.effects.push(time, entity.effects);
    this.seat(time, track, entity.vehicle);
  }

  keyframe(keyframe: KeyframeData): void {
    const time = keyframe.timeMs;
    const seen = new Set<number>();
    for (const entity of keyframe.entities) {
      seen.add(entity.entityId);
      const track = this.current.get(entity.entityId);
      if (track?.isOpen() === true && track.positionCount > 0 && track.describes(entity)) {
        this.updateMetadata(time, track, entity.metadata);
        continue;
      }
      this.snapshot(time, entity, false);
    }
    for (const track of this.current.values()) {
      if (!seen.has(track.id) && track.isOpen()) this.remove(time, track.id);
    }
    for (const player of keyframe.players) this.playerTimeline(player.uuid).push(time, player);
    if (keyframe.target !== null) {
      const inventory = new Map<number, ItemStackData>();
      for (const slot of keyframe.target.inventory) {
        if (slot.item !== null) inventory.set(slot.slot, slot.item);
      }
      this.target.push(time, { ...keyframe.target, inventory });
      this.reviveTarget(time, keyframe.target.health);
    }
    this.day.push(time, { timeOfDay: dayTime(keyframe.timeOfDay), rain: keyframe.rain, thunder: keyframe.thunder });
  }

  private playerTimeline(uuid: string): TimelineBuilder<PlayerInfoData | null> {
    let timeline = this.players.get(uuid);
    if (timeline === undefined) {
      timeline = new TimelineBuilder();
      this.players.set(uuid, timeline);
    }
    return timeline;
  }

  private updateMetadata(time: number, track: TrackBuilder, update: EntityMetadataData): void {
    track.metadata.push(time, mergeMetadata(track.metadata.last(), update));
    if (update.health !== undefined && update.health > 0) track.revive(time);
  }

  private reviveTarget(time: number, health: number): void {
    if (health > 0) this.targetTrack?.revive(time);
  }

  private remove(time: number, entityId: number): void {
    this.current.get(entityId)?.close(time);
    this.dismount(time, entityId, new Set());
  }

  private seat(time: number, rider: TrackBuilder, vehicle: number | null): void {
    const previous = rider.vehicle.last() ?? null;
    if (previous === vehicle) return;
    if (previous !== null) this.riders.get(previous)?.delete(rider);
    if (vehicle !== null) {
      const seated = this.riders.get(vehicle) ?? new Set<TrackBuilder>();
      seated.add(rider);
      this.riders.set(vehicle, seated);
    }
    rider.vehicle.push(time, vehicle);
  }

  private dismount(time: number, vehicle: number, remaining: ReadonlySet<number>): void {
    for (const rider of [...this.riders.get(vehicle) ?? []]) {
      if (!remaining.has(rider.id)) this.seat(time, rider, null);
    }
  }

  private leaveDimension(time: number): void {
    for (const track of this.current.values()) {
      if (track !== this.targetTrack) track.close(time);
    }
    if (this.targetTrack !== null) this.seat(time, this.targetTrack, null);
  }

  private updateTarget(time: number, update: (previous: TargetSnapshot) => TargetSnapshot): void {
    this.target.push(time, update(this.target.last() ?? EMPTY_TARGET));
  }

  private block(time: number, world: number, x: number, y: number, z: number, state: number): void {
    let overlay = this.overlay.get(world);
    if (overlay === undefined) {
      overlay = new SparseBlockMap();
      this.overlay.set(world, overlay);
    }
    const previous = overlay.get(x, y, z) ?? this.initialState(world, x, y, z);
    overlay.set(x, y, z, state);
    this.blockTimes.push(time);
    this.blockCells.push(world, x, y, z, state, previous);
    this.markers.add(time, state === 0 ? 'block_break' : 'block_place');
  }

  event(event: ReplayEventData, world: number): number {
    const time = event.timeMs;
    switch (event.kind) {
      case 'spawn':
        this.snapshot(time, event.entity, true);
        return world;
      case 'remove':
        for (const id of event.entityIds) this.remove(time, id);
        return world;
      case 'move': {
        const track = this.current.get(event.entityId);
        const last = track?.lastPosition();
        if (track === undefined || last === undefined) return world;
        track.addPosition(time, {
          x: last.x + event.dx,
          y: last.y + event.dy,
          z: last.z + event.dz,
          yaw: event.yaw ?? last.yaw,
          pitch: event.pitch ?? last.pitch,
          headYaw: event.headYaw ?? last.headYaw,
          onGround: event.onGround,
          teleport: false,
        });
        return world;
      }
      case 'teleport': {
        const track = this.current.get(event.entityId);
        if (track === undefined) return world;
        const last = track.lastPosition();
        const far = last === undefined || Math.hypot(event.x - last.x, event.y - last.y, event.z - last.z) > TELEPORT_DISTANCE;
        const headYaw = event.headYaw ?? (track === this.targetTrack ? event.yaw : last?.headYaw ?? event.yaw);
        track.addPosition(time, { x: event.x, y: event.y, z: event.z, yaw: event.yaw, pitch: event.pitch, headYaw, onGround: event.onGround, teleport: far });
        return world;
      }
      case 'metadata': {
        const track = this.current.get(event.entityId);
        if (track !== undefined) this.updateMetadata(time, track, event.metadata);
        return world;
      }
      case 'equipment': {
        const track = this.current.get(event.entityId);
        track?.equipment.push(time, mergeEquipment(track.equipment.last(), event.equipment));
        return world;
      }
      case 'animation': {
        const track = this.current.get(event.entityId);
        if (event.animation === 'swing_main') track?.swing(time, false);
        if (event.animation === 'swing_off') track?.swing(time, true);
        return world;
      }
      case 'hurt':
        this.current.get(event.entityId)?.hurts.push(time);
        this.markers.add(time, 'damage');
        return world;
      case 'death':
        this.current.get(event.entityId)?.die(time);
        this.markers.add(time, 'death');
        return world;
      case 'effect': {
        const track = this.current.get(event.entityId);
        if (track === undefined) return world;
        const current = (track.effects.last() ?? []).filter((effect) => effect.effect !== event.effect.effect);
        track.effects.push(time, [...current, event.effect]);
        return world;
      }
      case 'effect_remove': {
        const track = this.current.get(event.entityId);
        if (track === undefined) return world;
        track.effects.push(time, (track.effects.last() ?? []).filter((effect) => effect.effect !== event.effect));
        return world;
      }
      case 'passengers': {
        const riders = new Set(event.passengers);
        this.dismount(time, event.vehicle, riders);
        for (const passenger of riders) {
          const rider = this.current.get(passenger);
          if (rider !== undefined) this.seat(time, rider, event.vehicle);
        }
        return world;
      }
      case 'pickup':
        return world;
      case 'block':
        this.block(time, world, event.x, event.y, event.z, event.state);
        return world;
      case 'break_progress':
        return world;
      case 'player_info':
        this.playerTimeline(event.player.uuid).push(time, event.player);
        return world;
      case 'player_remove':
        for (const uuid of event.uuids) this.playerTimeline(uuid).push(time, null);
        return world;
      case 'chat':
        if (event.chatKind !== 'action_bar') {
          this.chat.push({ timeMs: time, kind: event.chatKind, json: event.json, senderUuid: event.senderUuid });
          this.markers.add(time, 'chat');
        }
        return world;
      case 'target_health':
        this.updateTarget(time, (previous) => {
          if (previous.health !== null && event.health < previous.health) this.markers.add(time, 'damage');
          return { ...previous, health: event.health, food: event.food, saturation: event.saturation };
        });
        this.reviveTarget(time, event.health);
        return world;
      case 'target_attributes':
        this.updateTarget(time, (previous) => ({
          ...previous,
          maxHealth: event.maxHealth ?? previous.maxHealth,
          absorption: event.absorption ?? previous.absorption,
          armor: event.armor ?? previous.armor,
        }));
        return world;
      case 'target_experience':
        this.updateTarget(time, (previous) => ({ ...previous, xpLevel: event.level, xpProgress: event.progress }));
        return world;
      case 'target_slot':
        this.updateTarget(time, (previous) => ({ ...previous, selectedSlot: event.slot }));
        return world;
      case 'target_inventory':
        this.updateTarget(time, (previous) => {
          const inventory = new Map(event.replaceAll ? [] : previous.inventory);
          for (const slot of event.slots) {
            if (slot.item === null) inventory.delete(slot.slot);
            else inventory.set(slot.slot, slot.item);
          }
          return { ...previous, inventory };
        });
        return world;
      case 'target_gamemode':
        this.updateTarget(time, (previous) => ({ ...previous, gameMode: event.gameMode }));
        return world;
      case 'dimension':
        this.worlds.push(time, event.dimension.world);
        this.leaveDimension(time);
        return event.dimension.world;
      case 'time': {
        const previous = this.day.last();
        this.day.push(time, { timeOfDay: dayTime(event.timeOfDay), rain: previous?.rain ?? 0, thunder: previous?.thunder ?? 0 });
        return world;
      }
      case 'weather': {
        const previous = this.day.last();
        this.day.push(time, { timeOfDay: previous?.timeOfDay ?? NOON, rain: event.rain, thunder: event.thunder });
        return world;
      }
    }
  }

  build(): TimelineData {
    this.markers.markers.push({ timeMs: this.durationMs, kind: 'capture' });
    const players = new Map<string, TimelineSeries<PlayerInfoData | null>>();
    for (const [uuid, timeline] of this.players) players.set(uuid, timeline.build());
    return {
      durationMs: this.durationMs,
      targetEntityId: this.header.targetEntityId,
      targetUuid: this.header.targetUuid,
      targetName: this.header.targetName,
      tracks: this.tracks.map((track) => track.build()),
      players,
      target: this.target.build(),
      chat: this.chat,
      blocks: { times: Float64Array.from(this.blockTimes), cells: Int32Array.from(this.blockCells) },
      worlds: this.worlds.build(),
      day: this.day.build(),
      markers: this.markers.sorted(),
    };
  }
}

export function buildTimelineData(replay: ParsedReplay, initialState: InitialState): TimelineData {
  const keyframes = [...replay.keyframes].sort((left, right) => left.timeMs - right.timeMs);
  const initialWorld = keyframes[0]?.world ?? replay.worlds.keys().next().value ?? 0;
  const assembler = new TimelineAssembler(replay.header, initialWorld, initialState);
  let keyframeIndex = 0;
  let world = initialWorld;
  for (const event of replay.events) {
    for (let keyframe = keyframes[keyframeIndex]; keyframe !== undefined && keyframe.timeMs <= event.timeMs; keyframe = keyframes[keyframeIndex]) {
      assembler.keyframe(keyframe);
      world = keyframe.world;
      keyframeIndex += 1;
    }
    world = assembler.event(event, world);
  }
  for (const keyframe of keyframes.slice(keyframeIndex)) assembler.keyframe(keyframe);
  return assembler.build();
}
