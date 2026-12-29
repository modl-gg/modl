import { fromBinary } from '@bufbuild/protobuf';
import {
  type ReplayBlockEntity,
  type ReplayDimension,
  type ReplayEffect,
  type ReplayEntityMetadata,
  type ReplayEntitySnapshot,
  type ReplayEquipment,
  type ReplayEvent,
  type ReplayFrame,
  type ReplayHeader as ProtoHeader,
  type ReplayInventorySlot,
  type ReplayItemStack,
  type ReplayKeyframe,
  type ReplayPlayerInfo,
  type ReplayPosition,
  type ReplayTargetState,
  ReplayAnimation,
  ReplayChatKind,
  ReplayEquipmentSlot,
  ReplayFrameSchema,
  ReplayGameMode,
  ReplayPose,
} from '../../../../../proto/gen/ts/modl/v1/replay_format_pb.ts';
import { AIR_NAME, type BlockState } from './block-state.ts';
import { bareName } from './ids.ts';
import {
  type AnimationName,
  DEFAULT_DIMENSION,
  type DimensionInfo,
  type EffectData,
  type EntityMetadataData,
  type EntitySnapshotData,
  type EquipmentData,
  type EquipmentSlotName,
  type GameModeName,
  type InventorySlotData,
  type ItemStackData,
  type KeyframeData,
  type ParsedReplay,
  type PlayerInfoData,
  type PoseName,
  type ReplayEventData,
  ReplayFormatError,
  type ReplaySection,
  type ReplayWorld,
  type TargetStateData,
} from './replay-model.ts';
import {
  BIOME_CELLS,
  MAX_BLOCK_ENTITIES,
  MAX_BLOCK_STATES,
  MAX_DIMENSION_HEIGHT,
  MAX_EVENTS,
  MAX_FRAME_BYTES,
  MAX_KEYFRAMES,
  MAX_SECTIONS,
  MAX_SNAPSHOT_ENTRIES,
  MAX_STRINGS,
  SECTION_BLOCKS_PER_AXIS,
  SECTION_LIGHT_BYTES,
} from './replay-limits.ts';
import { SECTION_VOLUME, SectionBudget, type SectionStates, createStates, requireBlock, requireSection, sectionBytes } from './world-layout.ts';

const FIXED_POINT = 4096;

class StringTable {
  readonly values: string[] = [];

  add(values: readonly string[]): void {
    if (this.values.length + values.length > MAX_STRINGS) throw new ReplayFormatError('stringTableTooLarge');
    for (const value of values) this.values.push(value);
  }

  get(index: number): string {
    const value = this.values[index];
    if (value === undefined) throw new ReplayFormatError('stringOutOfRange');
    return value;
  }
}

interface WorldBuilder {
  dimension: DimensionInfo;
  readonly sections: ReplaySection[];
}

interface SectionFrame {
  readonly world: number;
  readonly x: number;
  readonly y: number;
  readonly z: number;
  readonly states: readonly number[];
  readonly skyLight: Uint8Array;
  readonly blockLight: Uint8Array;
  readonly biomes: readonly number[];
}

function readVarint(bytes: Uint8Array, offset: number): [number, number] {
  let value = 0;
  let shift = 0;
  let cursor = offset;
  for (;;) {
    if (cursor >= bytes.length) throw new ReplayFormatError('truncatedFrameLength');
    const byte = bytes[cursor] ?? 0;
    cursor += 1;
    value += (byte & 0x7f) * 2 ** shift;
    if ((byte & 0x80) === 0) break;
    shift += 7;
    if (shift > 35) throw new ReplayFormatError('frameLengthTooLarge');
  }
  return [value, cursor];
}

function largest(values: readonly number[]): number {
  let result = 0;
  for (const value of values) {
    if (value > result) result = value;
  }
  return result;
}

function fixed(value: bigint): number {
  return Number(value) / FIXED_POINT;
}

function position(value: ReplayPosition | undefined): [number, number, number] {
  if (value === undefined) return [0, 0, 0];
  return [fixed(value.x), fixed(value.y), fixed(value.z)];
}

function gameMode(value: ReplayGameMode): GameModeName | null {
  switch (value) {
    case ReplayGameMode.SURVIVAL:
      return 'survival';
    case ReplayGameMode.CREATIVE:
      return 'creative';
    case ReplayGameMode.ADVENTURE:
      return 'adventure';
    case ReplayGameMode.SPECTATOR:
      return 'spectator';
    case ReplayGameMode.UNSPECIFIED:
      return null;
  }
}

function pose(value: ReplayPose): PoseName | null {
  switch (value) {
    case ReplayPose.STANDING:
      return 'standing';
    case ReplayPose.FALL_FLYING:
      return 'fall_flying';
    case ReplayPose.SLEEPING:
      return 'sleeping';
    case ReplayPose.SWIMMING:
      return 'swimming';
    case ReplayPose.SPIN_ATTACK:
      return 'spin_attack';
    case ReplayPose.CROUCHING:
      return 'crouching';
    case ReplayPose.LONG_JUMPING:
      return 'long_jumping';
    case ReplayPose.DYING:
      return 'dying';
    case ReplayPose.SITTING:
      return 'sitting';
    case ReplayPose.UNSPECIFIED:
      return null;
  }
}

function equipmentSlot(value: ReplayEquipmentSlot): EquipmentSlotName | null {
  switch (value) {
    case ReplayEquipmentSlot.MAIN_HAND:
      return 'mainhand';
    case ReplayEquipmentSlot.OFF_HAND:
      return 'offhand';
    case ReplayEquipmentSlot.HEAD:
      return 'head';
    case ReplayEquipmentSlot.CHEST:
      return 'chest';
    case ReplayEquipmentSlot.LEGS:
      return 'legs';
    case ReplayEquipmentSlot.FEET:
      return 'feet';
    case ReplayEquipmentSlot.BODY:
      return 'body';
    case ReplayEquipmentSlot.SADDLE:
      return 'saddle';
    case ReplayEquipmentSlot.UNSPECIFIED:
      return null;
  }
}

function animation(value: ReplayAnimation): AnimationName | null {
  switch (value) {
    case ReplayAnimation.SWING_MAIN_HAND:
      return 'swing_main';
    case ReplayAnimation.SWING_OFF_HAND:
      return 'swing_off';
    case ReplayAnimation.CRITICAL_HIT:
      return 'critical';
    case ReplayAnimation.MAGIC_CRITICAL_HIT:
      return 'magic_critical';
    case ReplayAnimation.WAKE_UP:
      return 'wake_up';
    case ReplayAnimation.UNSPECIFIED:
      return null;
  }
}

function chatKind(value: ReplayChatKind): 'system' | 'player' | 'action_bar' {
  switch (value) {
    case ReplayChatKind.PLAYER:
      return 'player';
    case ReplayChatKind.ACTION_BAR:
      return 'action_bar';
    case ReplayChatKind.SYSTEM:
    case ReplayChatKind.UNSPECIFIED:
      return 'system';
  }
}

class FrameDecoder {
  readonly strings = new StringTable();
  readonly palette: BlockState[] = [];
  readonly worlds = new Map<number, WorldBuilder>();
  readonly keyframes: KeyframeData[] = [];
  readonly events: ReplayEventData[] = [];
  header: ProtoHeader | null = null;
  durationMs: number | null = null;
  private lastBatchStart = 0;
  private sectionCount = 0;
  private readonly budget = new SectionBudget();
  private blockEntityCount = 0;
  private eventCount = 0;
  private snapshotEntries = 0;

  addPalette(states: readonly { name: string; properties: readonly { name: string; value: string }[] }[]): void {
    if (this.palette.length + states.length > MAX_BLOCK_STATES) throw new ReplayFormatError('paletteTooLarge');
    for (const state of states) {
      const properties: Record<string, string> = {};
      for (const property of state.properties) properties[property.name] = property.value;
      const decoded: BlockState = { name: bareName(state.name), properties };
      if (this.palette.length === 0 && decoded.name !== AIR_NAME) throw new ReplayFormatError('paletteWithoutAir');
      this.palette.push(decoded);
    }
  }

  private stateIndex(value: number): number {
    if (value >= this.palette.length) throw new ReplayFormatError('blockStateOutOfRange');
    return value;
  }

  dimension(value: ReplayDimension | undefined): DimensionInfo {
    if (value === undefined) return { ...DEFAULT_DIMENSION, world: 0 };
    if (value.height === 0 || value.height > MAX_DIMENSION_HEIGHT || value.height % SECTION_BLOCKS_PER_AXIS !== 0) throw new ReplayFormatError('invalidDimensionHeight');
    return { world: value.world, key: value.key === '' ? DEFAULT_DIMENSION.key : value.key, minY: value.minY, height: value.height, hasSkyLight: value.hasSkyLight };
  }

  private world(index: number): WorldBuilder {
    let world = this.worlds.get(index);
    if (world === undefined) {
      const base = this.header?.dimension;
      world = { dimension: { ...this.dimension(base), world: index }, sections: [] };
      this.worlds.set(index, world);
    }
    return world;
  }

  section(value: SectionFrame): void {
    if (value.states.length !== SECTION_VOLUME && value.states.length !== 0) throw new ReplayFormatError('incompleteSection');
    requireSection(value.x, value.y, value.z);
    if (++this.sectionCount > MAX_SECTIONS) throw new ReplayFormatError('tooManySections');
    const largestState = largest(value.states);
    const states = largestState === 0 ? null : this.sectionStates(value.states, largestState);
    const skyLight = value.skyLight.length === SECTION_LIGHT_BYTES ? value.skyLight.slice() : null;
    const blockLight = value.blockLight.length === SECTION_LIGHT_BYTES ? value.blockLight.slice() : null;
    const biomes = this.sectionBiomes(value.biomes);
    if (states === null && skyLight === null && blockLight === null && biomes === null) return;
    this.budget.charge(sectionBytes(largestState, skyLight?.length ?? 0, blockLight?.length ?? 0, biomes?.length ?? 0));
    this.world(value.world).sections.push({ x: value.x, y: value.y, z: value.z, states, skyLight, blockLight, biomes });
  }

  private sectionStates(values: readonly number[], largestState: number): SectionStates {
    this.stateIndex(largestState);
    const states = createStates(largestState);
    states.set(values);
    return states;
  }

  private sectionBiomes(values: readonly number[]): Uint32Array<ArrayBuffer> | null {
    if (values.length !== BIOME_CELLS) return null;
    const biomes = Uint32Array.from(values);
    for (const biome of biomes) {
      if (biome >= this.strings.values.length) throw new ReplayFormatError('biomeOutOfRange');
    }
    return biomes;
  }

  blockEntity(value: ReplayBlockEntity): void {
    if (++this.blockEntityCount > MAX_BLOCK_ENTITIES) throw new ReplayFormatError('tooManyBlockEntities');
    requireBlock(value.x, value.y, value.z);
  }

  item(value: ReplayItemStack | undefined): ItemStackData | null {
    if (value === undefined) return null;
    return {
      item: this.strings.get(value.item),
      count: value.count,
      enchanted: value.enchanted,
      dyeColor: value.dyeColor ?? null,
      damage: value.damage,
      maxDamage: value.maxDamage,
    };
  }

  metadata(value: ReplayEntityMetadata | undefined): EntityMetadataData {
    if (value === undefined) return {};
    const flags = value.flags;
    const decodedPose = value.pose === undefined ? null : pose(value.pose);
    return {
      ...(flags === undefined ? {} : {
        flags: {
          onFire: flags.onFire,
          sneaking: flags.sneaking,
          sprinting: flags.sprinting,
          swimming: flags.swimming,
          invisible: flags.invisible,
          glowing: flags.glowing,
          gliding: flags.gliding,
        },
      }),
      ...(decodedPose === null ? {} : { pose: decodedPose }),
      ...(value.item === undefined ? {} : { item: this.item(value.item) }),
      ...(value.customName === undefined ? {} : { customName: value.customName }),
      ...(value.customNameVisible === undefined ? {} : { customNameVisible: value.customNameVisible }),
      ...(value.baby === undefined ? {} : { baby: value.baby }),
      ...(value.health === undefined ? {} : { health: value.health }),
      ...(value.blockState === undefined ? {} : { blockState: this.stateIndex(value.blockState) }),
      ...(value.variant === undefined ? {} : { variant: value.variant }),
    };
  }

  private countEntries(values: readonly unknown[]): void {
    this.snapshotEntries += values.length;
    if (this.snapshotEntries > MAX_SNAPSHOT_ENTRIES) throw new ReplayFormatError('tooManySnapshotEntries');
  }

  equipment(values: readonly ReplayEquipment[]): EquipmentData[] {
    this.countEntries(values);
    const result: EquipmentData[] = [];
    for (const value of values) {
      const slot = equipmentSlot(value.slot);
      if (slot !== null) result.push({ slot, item: this.item(value.item) });
    }
    return result;
  }

  effect(value: ReplayEffect | undefined): EffectData | null {
    if (value === undefined) return null;
    return { effect: this.strings.get(value.effect), amplifier: value.amplifier, durationTicks: value.durationTicks };
  }

  entity(value: ReplayEntitySnapshot): EntitySnapshotData {
    const [x, y, z] = position(value.position);
    this.countEntries(value.effects);
    return {
      entityId: value.entityId,
      type: this.strings.get(value.type),
      uuid: value.uuid === '' ? null : value.uuid,
      x,
      y,
      z,
      yaw: value.yaw,
      pitch: value.pitch,
      headYaw: value.headYaw,
      onGround: value.onGround,
      metadata: this.metadata(value.metadata),
      equipment: this.equipment(value.equipment),
      effects: value.effects.map((effect) => this.effect(effect)).filter((effect) => effect !== null),
      vehicle: value.vehicle ?? null,
    };
  }

  player(value: ReplayPlayerInfo): PlayerInfoData {
    return {
      uuid: value.uuid,
      name: value.name,
      skin: value.skinHash === '' ? null : { kind: 'hash', hash: value.skinHash },
      slim: value.slim,
      gameMode: gameMode(value.gameMode),
    };
  }

  slots(values: readonly ReplayInventorySlot[]): InventorySlotData[] {
    this.countEntries(values);
    return values.map((value) => ({ slot: value.slot, item: this.item(value.item) }));
  }

  target(value: ReplayTargetState | undefined): TargetStateData | null {
    if (value === undefined) return null;
    return {
      health: value.health,
      maxHealth: value.maxHealth,
      absorption: value.absorption,
      food: value.food,
      saturation: value.saturation,
      armor: value.armor,
      xpLevel: value.xpLevel,
      xpProgress: value.xpProgress,
      selectedSlot: value.selectedSlot,
      gameMode: gameMode(value.gameMode),
      inventory: this.slots(value.inventory),
    };
  }

  keyframe(value: ReplayKeyframe): void {
    if (this.keyframes.length >= MAX_KEYFRAMES) throw new ReplayFormatError('tooManyKeyframes');
    this.countEntries(value.players);
    this.countEntries(value.entities);
    this.keyframes.push({
      timeMs: value.timeMs,
      world: value.world,
      players: value.players.map((player) => this.player(player)),
      entities: value.entities.map((entity) => this.entity(entity)),
      target: this.target(value.target),
      timeOfDay: Number(value.timeOfDay),
      rain: value.rain,
      thunder: value.thunder,
    });
  }

  batch(startMs: number, events: readonly ReplayEvent[]): void {
    if (startMs < this.lastBatchStart) throw new ReplayFormatError('batchesOutOfOrder');
    let time = startMs;
    for (const event of events) {
      if (++this.eventCount > MAX_EVENTS) throw new ReplayFormatError('tooManyEvents');
      time += event.deltaMs;
      const decoded = this.event(time, event);
      if (decoded !== null) this.events.push(decoded);
    }
    this.lastBatchStart = time;
  }

  private event(timeMs: number, event: ReplayEvent): ReplayEventData | null {
    const value = event.event;
    switch (value.case) {
      case 'entitySpawn':
        return value.value.entity === undefined ? null : { kind: 'spawn', timeMs, entity: this.entity(value.value.entity) };
      case 'entityRemove':
        return { kind: 'remove', timeMs, entityIds: value.value.entityIds };
      case 'entityMove': {
        const move = value.value;
        return {
          kind: 'move', timeMs, entityId: move.entityId, dx: move.dx / FIXED_POINT, dy: move.dy / FIXED_POINT, dz: move.dz / FIXED_POINT,
          yaw: move.yaw ?? null, pitch: move.pitch ?? null, headYaw: move.headYaw ?? null, onGround: move.onGround,
        };
      }
      case 'entityTeleport': {
        const [x, y, z] = position(value.value.position);
        return { kind: 'teleport', timeMs, entityId: value.value.entityId, x, y, z, yaw: value.value.yaw, pitch: value.value.pitch, headYaw: null, onGround: value.value.onGround };
      }
      case 'entityMetadata':
        return { kind: 'metadata', timeMs, entityId: value.value.entityId, metadata: this.metadata(value.value.metadata) };
      case 'entityEquipment':
        return { kind: 'equipment', timeMs, entityId: value.value.entityId, equipment: this.equipment(value.value.equipment) };
      case 'entityAnimation': {
        const name = animation(value.value.animation);
        return name === null ? null : { kind: 'animation', timeMs, entityId: value.value.entityId, animation: name };
      }
      case 'entityHurt':
        return { kind: 'hurt', timeMs, entityId: value.value.entityId };
      case 'entityDeath':
        return { kind: 'death', timeMs, entityId: value.value.entityId };
      case 'entityEffect': {
        const effect = this.effect(value.value.effect);
        return effect === null ? null : { kind: 'effect', timeMs, entityId: value.value.entityId, effect };
      }
      case 'entityEffectRemove':
        return { kind: 'effect_remove', timeMs, entityId: value.value.entityId, effect: this.strings.get(value.value.effect) };
      case 'entityPassengers':
        return { kind: 'passengers', timeMs, vehicle: value.value.vehicle, passengers: value.value.passengers };
      case 'itemPickup':
        return { kind: 'pickup', timeMs, collected: value.value.collected, collector: value.value.collector };
      case 'blockChange': {
        const change = value.value;
        requireBlock(change.x, change.y, change.z);
        return { kind: 'block', timeMs, x: change.x, y: change.y, z: change.z, state: this.stateIndex(change.state) };
      }
      case 'blockBreakProgress':
        return { kind: 'break_progress', timeMs, entityId: value.value.entityId, x: value.value.x, y: value.value.y, z: value.value.z, stage: value.value.stage };
      case 'playerInfo':
        return value.value.player === undefined ? null : { kind: 'player_info', timeMs, player: this.player(value.value.player) };
      case 'playerInfoRemove':
        return { kind: 'player_remove', timeMs, uuids: value.value.uuids };
      case 'chat':
        return { kind: 'chat', timeMs, chatKind: chatKind(value.value.kind), json: value.value.componentJson, senderUuid: value.value.senderUuid === '' ? null : value.value.senderUuid };
      case 'targetHealth':
        return { kind: 'target_health', timeMs, health: value.value.health, food: value.value.food, saturation: value.value.saturation };
      case 'targetAttributes':
        return { kind: 'target_attributes', timeMs, maxHealth: value.value.maxHealth ?? null, absorption: value.value.absorption ?? null, armor: value.value.armor ?? null };
      case 'targetExperience':
        return { kind: 'target_experience', timeMs, level: value.value.level, progress: value.value.progress };
      case 'targetSelectedSlot':
        return { kind: 'target_slot', timeMs, slot: value.value.slot };
      case 'targetInventory':
        return { kind: 'target_inventory', timeMs, replaceAll: value.value.replaceAll, slots: this.slots(value.value.slots) };
      case 'targetGameMode':
        return { kind: 'target_gamemode', timeMs, gameMode: gameMode(value.value.gameMode) };
      case 'dimensionChange': {
        const dimension = this.dimension(value.value.dimension);
        this.world(dimension.world).dimension = dimension;
        return { kind: 'dimension', timeMs, dimension };
      }
      case 'worldTime':
        return { kind: 'time', timeMs, timeOfDay: Number(value.value.timeOfDay) };
      case 'weather':
        return { kind: 'weather', timeMs, rain: value.value.rain, thunder: value.value.thunder };
      case 'blockEntity':
        this.blockEntity(value.value);
        return null;
      case undefined:
        return null;
    }
  }
}

function decodeFrame(bytes: Uint8Array): ReplayFrame['frame'] {
  try {
    return fromBinary(ReplayFrameSchema, bytes).frame;
  } catch {
    throw new ReplayFormatError('malformedFrame');
  }
}

export function decodeFrames(bytes: Uint8Array): ParsedReplay {
  const decoder = new FrameDecoder();
  let offset = 0;
  let first = true;
  while (offset < bytes.length) {
    const [length, start] = readVarint(bytes, offset);
    if (length > MAX_FRAME_BYTES || start + length > bytes.length) throw new ReplayFormatError('truncatedFrame');
    const frame = decodeFrame(bytes.subarray(start, start + length));
    offset = start + length;
    if (first && frame.case !== 'header') throw new ReplayFormatError('firstFrameNotHeader');
    first = false;
    switch (frame.case) {
      case 'header':
        if (decoder.header !== null) throw new ReplayFormatError('duplicateHeader');
        decoder.header = frame.value;
        break;
      case 'strings':
        decoder.strings.add(frame.value.values);
        break;
      case 'blockPalette':
        decoder.addPalette(frame.value.states);
        break;
      case 'section':
        decoder.section(frame.value);
        break;
      case 'blockEntity':
        decoder.blockEntity(frame.value);
        break;
      case 'keyframe':
        decoder.keyframe(frame.value);
        break;
      case 'events':
        decoder.batch(frame.value.startMs, frame.value.events);
        break;
      case 'end':
        decoder.durationMs = frame.value.durationMs;
        break;
      case undefined:
        break;
    }
  }
  const header = decoder.header;
  if (header === null) throw new ReplayFormatError('missingHeader');
  const dimension = decoder.dimension(header.dimension);
  const worlds = new Map<number, ReplayWorld>();
  for (const [index, world] of decoder.worlds) worlds.set(index, world);
  if (!worlds.has(dimension.world)) worlds.set(dimension.world, { dimension, sections: [] });
  const lastEvent = decoder.events.at(-1)?.timeMs ?? 0;
  const durationMs = decoder.durationMs ?? Math.max(header.durationMs, lastEvent);
  return {
    header: {
      formatVersion: header.formatVersion,
      minecraftVersion: header.minecraftVersion,
      dimension: dimension.key,
      minY: dimension.minY,
      height: dimension.height,
      startEpochMs: Number(header.windowStartEpochMs),
      durationMs,
      targetUuid: header.targetUuid === '' ? null : header.targetUuid,
      targetName: header.targetName === '' ? null : header.targetName,
      targetEntityId: header.targetEntityId === 0 ? null : header.targetEntityId,
      hardcore: header.hardcore,
      lightRecorded: header.lightRecorded,
      radiusBlocks: header.radiusBlocks,
    },
    palette: decoder.palette.length === 0 ? [{ name: AIR_NAME, properties: {} }] : decoder.palette,
    biomeKeys: decoder.strings.values,
    worlds,
    keyframes: decoder.keyframes,
    events: decoder.events,
  };
}
