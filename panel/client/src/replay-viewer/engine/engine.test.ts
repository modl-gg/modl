import test from 'node:test';
import assert from 'node:assert/strict';
import type { EntitySnapshotData, KeyframeData, ParsedReplay, ReplayEventData } from '../format/replay-model.ts';
import { BlockCursor } from './block-cursor.ts';
import { buildTimelineData } from './build-timeline.ts';
import { CHAT_BUDGET, formatChat } from './chat-format.ts';
import { type EntityTrack, ReplayTimeline } from './replay-timeline.ts';
import { parseTimelineData } from './timeline-data.ts';

function timelineOf(events: ReplayEventData[], initialState: (world: number, x: number, y: number, z: number) => number = () => 0): ReplayTimeline {
  return new ReplayTimeline(buildTimelineData(replay(events), initialState));
}

const TARGET = { targetEntityId: 1, targetUuid: 'target', targetName: 'Alex' } as const;

function recorded(events: ReplayEventData[], keyframes: KeyframeData[] = []): ReplayTimeline {
  const parsed = replay(events);
  return new ReplayTimeline(buildTimelineData({ ...parsed, keyframes, header: { ...parsed.header, ...TARGET } }, () => 0));
}

function trackOf(timeline: ReplayTimeline, id: number, time = 0): EntityTrack {
  const track = timeline.entity(id, time);
  assert.ok(track !== null);
  return track;
}

function entity(entityId: number, x: number, overrides: Partial<EntitySnapshotData> = {}): EntitySnapshotData {
  return { entityId, type: 'minecraft:zombie', uuid: null, x, y: 64, z: 0, yaw: 0, pitch: 0, headYaw: 0, onGround: true, metadata: {}, equipment: [], effects: [], vehicle: null, ...overrides };
}

function targetEntity(overrides: Partial<EntitySnapshotData> = {}): EntitySnapshotData {
  return entity(1, 0, { type: 'minecraft:player', uuid: 'target', ...overrides });
}

function keyframe(timeMs: number, entities: EntitySnapshotData[]): KeyframeData {
  return { timeMs, world: 0, players: [], entities, target: null, timeOfDay: 6000, rain: 0, thunder: 0 };
}

function moveBy(timeMs: number, entityId: number, dx: number, yaw: number | null = null): ReplayEventData {
  return { kind: 'move', timeMs, entityId, dx, dy: 0, dz: 0, yaw, pitch: null, headYaw: yaw, onGround: true };
}

function teleport(timeMs: number, entityId: number, x: number, yaw: number): ReplayEventData {
  return { kind: 'teleport', timeMs, entityId, x, y: 64, z: 0, yaw, pitch: 0, headYaw: null, onGround: true };
}

function health(timeMs: number, value: number): ReplayEventData {
  return { kind: 'target_health', timeMs, health: value, food: 20, saturation: 5 };
}

function replay(events: ReplayEventData[]): ParsedReplay {
  return {
    header: {
      formatVersion: 5, minecraftVersion: '26.1.2', dimension: 'minecraft:overworld', minY: -64, height: 384, startEpochMs: 0, durationMs: 10000,
      targetUuid: null, targetName: null, targetEntityId: null, hardcore: false, lightRecorded: false, radiusBlocks: 64,
    },
    palette: [{ name: 'air', properties: {} }, { name: 'stone', properties: {} }, { name: 'dirt', properties: {} }],
    biomeKeys: [],
    worlds: new Map([[0, { dimension: { world: 0, key: 'minecraft:overworld', minY: -64, height: 384, hasSkyLight: true }, sections: [] }]]),
    keyframes: [],
    events,
  };
}

void test('block seeks restore the exact state backwards and forwards', () => {
  const timeline = timelineOf([
    { kind: 'block', timeMs: 1000, x: 0, y: 0, z: 0, state: 1 },
    { kind: 'block', timeMs: 2000, x: 0, y: 0, z: 0, state: 2 },
    { kind: 'block', timeMs: 3000, x: 0, y: 0, z: 0, state: 0 },
  ], () => 1);
  const cursor = new BlockCursor(timeline.blocks, 0);
  const at = new Map<string, number>([['0,0,0', 1]]);
  const apply = (time: number): number => {
    for (const change of cursor.moveTo(time)) at.set(`${String(change.x)},${String(change.y)},${String(change.z)}`, change.state);
    return at.get('0,0,0') ?? -1;
  };
  assert.equal(apply(3500), 0);
  assert.equal(apply(2500), 2);
  assert.equal(apply(500), 1);
  assert.equal(apply(2000), 2);
  assert.equal(apply(10000), 0);
  assert.deepEqual(timeline.markers.map((marker) => marker.kind), ['block_place', 'block_place', 'block_break', 'capture']);
});

void test('an entity rests until shortly before its next sample and respects presence', () => {
  const timeline = timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0) },
    { kind: 'move', timeMs: 1000, entityId: 7, dx: 2, dy: 0, dz: 0, yaw: 90, pitch: null, headYaw: null, onGround: true },
    { kind: 'remove', timeMs: 2000, entityIds: [7] },
  ]);
  const track = trackOf(timeline, 7);
  assert.equal(track.pose(500)?.x, 0);
  assert.equal(track.pose(500)?.speed, 0);
  assert.equal(track.pose(900)?.x, 1);
  assert.equal(track.pose(900)?.yaw, 45);
  assert.equal(track.pose(900)?.speed, 10);
  assert.ok(track.present(1999));
  assert.ok(!track.present(2000));
});

void test('entities the server updates once a second move over the whole second', () => {
  const timeline = timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0, { type: 'minecraft:arrow' }) },
    moveBy(1000, 7, 2, 90),
  ]);
  assert.equal(trackOf(timeline, 7).pose(500)?.x, 1);
  assert.equal(trackOf(timeline, 7).pose(500)?.yaw, 45);
});

void test('the aim of the target snaps where it was recorded, not over the idle time before it', () => {
  const track = trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity() },
    moveBy(2000, 1, 0, 90),
    moveBy(2050, 1, 1),
  ]), 1);
  assert.equal(track.pose(1900)?.headYaw, 0);
  assert.equal(track.pose(1950)?.headYaw, 45);
  assert.equal(track.pose(2000)?.headYaw, 90);
  assert.equal(track.pose(2025)?.x, 0.5);
});

function look(timeMs: number, yaw: number): ReplayEventData {
  return moveBy(timeMs, 1, 0, yaw);
}

function swing(timeMs: number, animation: 'swing_main' | 'swing_off' = 'swing_main'): ReplayEventData {
  return { kind: 'animation', timeMs, entityId: 1, animation };
}

void test('the body of a standing player stays until the head has turned far enough', () => {
  const track = trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity() },
    look(1000, 40),
    look(2000, 90),
  ]), 1);
  assert.deepEqual([track.pose(1500)?.yaw, track.pose(1500)?.headYaw], [0, 40]);
  assert.deepEqual([track.pose(2500)?.yaw, track.pose(2500)?.headYaw], [40, 90]);
});

void test('the body of a player turns to where they walk, forwards when they walk back', () => {
  const steps = (dx: number): ReplayEventData[] => Array.from({ length: 40 }, (_, step) => moveBy((step + 1) * 50, 1, dx));
  const bodyAfter = (dx: number): number => trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity({ yaw: -70, headYaw: -70 }) },
    ...steps(dx),
  ]), 1).pose(2000)?.yaw ?? Number.NaN;
  assert.ok(Math.abs(bodyAfter(0.2) + 90) < 0.1);
  assert.ok(Math.abs(bodyAfter(-0.2) + 90) < 0.1);
});

void test('a swing turns the body to the aim, and the body is the same however the time was reached', () => {
  const track = trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity() },
    look(1000, 40),
    swing(2000),
    look(4000, 41),
  ]), 1);
  const before = track.pose(1900)?.yaw;
  assert.ok(Math.abs((track.pose(3000)?.yaw ?? 0) - 40) < 10);
  assert.equal(track.pose(1900)?.yaw, before);
  assert.equal(before, 0);
});

void test('the last look of a player still pulls the body along when it falls between two ticks', () => {
  const track = trackOf(recorded([{ kind: 'spawn', timeMs: 0, entity: targetEntity() }, look(1000, 60), look(1037, 120)]), 1);
  assert.equal(track.pose(5000)?.yaw, 70);
});

void test('the body of a removed player does not turn towards the one who comes back', () => {
  const track = trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity() },
    { kind: 'remove', timeMs: 700, entityIds: [1] },
    { kind: 'spawn', timeMs: 700, entity: targetEntity({ yaw: 170, headYaw: 170 }) },
  ]), 1);
  assert.equal(track.pose(690)?.yaw, 0);
  assert.equal(track.pose(700)?.yaw, 170);
});

void test('a body turn after a very long rest is worked out without visiting the rest', () => {
  const late = 4_000_000_000;
  const started = performance.now();
  const track = trackOf(recorded([{ kind: 'spawn', timeMs: 0, entity: targetEntity() }, look(late, 90)]), 1);
  assert.equal(track.pose(late + 100)?.yaw, 40);
  assert.ok(performance.now() - started < 1000);
});

void test('a held mining swing starts again only once it is halfway', () => {
  const track = trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity() },
    ...Array.from({ length: 5 }, (_, tick) => swing(1000 + tick * 50)),
    swing(1210, 'swing_off'),
  ]), 1);
  assert.equal(track.swingProgress(1150, false), 0.5);
  assert.equal(track.swingProgress(1200, false), 0);
  assert.equal(track.swingProgress(1210, true), null);
});

void test('an entity id used again for another entity gives two tracks', () => {
  const timeline = timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0, { uuid: 'a' }) },
    { kind: 'remove', timeMs: 1000, entityIds: [7] },
    { kind: 'spawn', timeMs: 2000, entity: entity(7, 50, { uuid: 'b' }) },
    { kind: 'spawn', timeMs: 3000, entity: entity(7, 90, { uuid: 'c' }) },
  ]);
  assert.deepEqual(timeline.tracks.map((track) => track.uuid), ['a', 'b', 'c']);
  assert.equal(timeline.entity(7, 500)?.uuid, 'a');
  assert.equal(timeline.entity(7, 1500)?.uuid, 'a');
  assert.equal(timeline.entity(7, 2500)?.uuid, 'b');
  assert.equal(timeline.entity(7, 3500)?.uuid, 'c');
  assert.equal(timeline.tracks[1]?.present(3000), false);
  assert.ok(timeline.has(7));
  assert.equal(timeline.entity(8, 0), null);
});

void test('the same entity coming back reopens its track', () => {
  const timeline = timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0, { uuid: 'a' }) },
    { kind: 'remove', timeMs: 1000, entityIds: [7] },
    { kind: 'spawn', timeMs: 2000, entity: entity(7, 5, { uuid: 'a' }) },
  ]);
  assert.equal(timeline.tracks.length, 1);
  const track = trackOf(timeline, 7);
  assert.deepEqual([500, 1500, 2500].map((time) => track.present(time)), [true, false, true]);
});

void test('a keyframe with another entity under an open id starts a new track', () => {
  const timeline = recorded([], [
    keyframe(0, [entity(7, 0, { uuid: 'a' })]),
    keyframe(5000, [entity(7, 40, { type: 'minecraft:cow', uuid: 'b' })]),
  ]);
  assert.deepEqual(timeline.tracks.map((track) => track.type), ['minecraft:zombie', 'minecraft:cow']);
  assert.equal(timeline.entity(7, 4999)?.type, 'minecraft:zombie');
  assert.equal(timeline.entity(7, 5000)?.pose(5000)?.x, 40);
});

void test('a dead target stands up when its health comes back and can die again', () => {
  const track = trackOf(recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity() },
    health(1000, 0),
    { kind: 'death', timeMs: 1000, entityId: 1 },
    { kind: 'death', timeMs: 1100, entityId: 1 },
    health(1200, 0),
    health(3000, 20),
    { kind: 'death', timeMs: 6000, entityId: 1 },
  ]), 1);
  assert.equal(track.deathTime(999), null);
  assert.equal(track.deathTime(2000), 1000);
  assert.equal(track.deathTime(3000), null);
  assert.equal(track.deathTime(6500), 500);
});

void test('a keyframe with living target state ends a death', () => {
  const state: KeyframeData['target'] = { health: 20, maxHealth: 20, absorption: 0, food: 20, saturation: 5, armor: 0, xpLevel: 0, xpProgress: 0, selectedSlot: 0, gameMode: 'survival', inventory: [] };
  const track = trackOf(recorded(
    [{ kind: 'spawn', timeMs: 0, entity: targetEntity() }, { kind: 'death', timeMs: 1000, entityId: 1 }],
    [{ ...keyframe(5000, [targetEntity()]), target: state }],
  ), 1);
  assert.equal(track.deathTime(4000), 3000);
  assert.equal(track.deathTime(5000), null);
});

void test('metadata with health revives any entity and metadata without health does not', () => {
  const track = trackOf(timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0) },
    { kind: 'death', timeMs: 1000, entityId: 7 },
    { kind: 'metadata', timeMs: 2000, entityId: 7, metadata: { baby: true } },
    { kind: 'metadata', timeMs: 3000, entityId: 7, metadata: { health: 10 } },
  ]), 7);
  assert.equal(track.deathTime(2500), 1500);
  assert.equal(track.deathTime(3500), null);
});

void test('a dimension change leaves only the target', () => {
  const timeline = recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity({ vehicle: 7 }) },
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0) },
    { kind: 'dimension', timeMs: 1000, dimension: { world: 1, key: 'minecraft:the_nether', minY: 0, height: 256, hasSkyLight: false } },
  ]);
  assert.ok(trackOf(timeline, 7).present(999));
  assert.ok(!trackOf(timeline, 7).present(1000));
  assert.ok(trackOf(timeline, 1).present(1000));
  assert.equal(trackOf(timeline, 1).vehicle.at(1000), null);
});

void test('a teleport turns the head of the target and keeps the head of everybody else', () => {
  const timeline = recorded([
    { kind: 'spawn', timeMs: 0, entity: targetEntity({ headYaw: 10 }) },
    { kind: 'spawn', timeMs: 0, entity: entity(7, 0, { headYaw: 10 }) },
    teleport(100, 1, 1, 90),
    teleport(100, 7, 1, 90),
  ]);
  assert.equal(trackOf(timeline, 1).pose(100)?.headYaw, 90);
  assert.equal(trackOf(timeline, 7).pose(100)?.headYaw, 10);
  assert.equal(trackOf(timeline, 7).pose(100)?.yaw, 90);
});

const HORSE_SEAT = 64 + 1.44 - 0.6;

function horse(overrides: Partial<EntitySnapshotData> = {}): EntitySnapshotData {
  return entity(7, 0, { type: 'minecraft:horse', yaw: 45, ...overrides });
}

function assertNear(actual: number | undefined, expected: number): void {
  assert.ok(actual !== undefined && Math.abs(actual - expected) < 1e-9, `${String(actual)} is not ${String(expected)}`);
}

void test('a rider moves and turns with its vehicle and keeps its own look', () => {
  const timeline = recorded([
    { kind: 'spawn', timeMs: 0, entity: horse() },
    { kind: 'spawn', timeMs: 0, entity: targetEntity({ yaw: 10, headYaw: 20 }) },
    { kind: 'passengers', timeMs: 100, vehicle: 7, passengers: [1] },
    moveBy(1000, 7, 5),
  ]);
  const pose = timeline.entityPose(trackOf(timeline, 1), 1000);
  assert.ok(pose !== null);
  assert.equal(pose.x, 5);
  assertNear(pose.y, HORSE_SEAT);
  assert.deepEqual([pose.yaw, pose.headYaw, pose.riding, pose.onGround, pose.speed], [45, 20, true, false, 0]);
  assert.equal(timeline.entityPose(trackOf(timeline, 1), 50)?.riding, false);
});

void test('nested riders add up their seats and a cycle ends', () => {
  const nested = recorded([
    { kind: 'spawn', timeMs: 0, entity: horse() },
    { kind: 'spawn', timeMs: 0, entity: entity(8, 0, { type: 'minecraft:pig', vehicle: 7 }) },
    { kind: 'spawn', timeMs: 0, entity: targetEntity({ vehicle: 8 }) },
  ]);
  assertNear(nested.entityPose(trackOf(nested, 1), 0)?.y, 64 + 1.44 + 0.87 - 0.6);
  const cycle = recorded([
    { kind: 'spawn', timeMs: 0, entity: horse({ vehicle: 1 }) },
    { kind: 'spawn', timeMs: 0, entity: targetEntity({ vehicle: 7 }) },
  ]);
  assertNear(cycle.entityPose(trackOf(cycle, 1), 0)?.y, HORSE_SEAT);
});

void test('a rider of an unknown vehicle stays at its own position', () => {
  const timeline = recorded([{ kind: 'spawn', timeMs: 0, entity: targetEntity({ vehicle: 99, x: 3 }) }]);
  const pose = timeline.entityPose(trackOf(timeline, 1), 0);
  assert.ok(pose !== null);
  assert.equal(pose.x, 3);
  assert.equal(pose.riding, false);
});

const RIDE: readonly ReplayEventData[] = [
  { kind: 'spawn', timeMs: 0, entity: horse() },
  { kind: 'spawn', timeMs: 0, entity: targetEntity() },
  { kind: 'passengers', timeMs: 0, vehicle: 7, passengers: [1] },
  moveBy(1000, 7, 30),
];

void test('a rider who gets off does not flash back to where the ride began', () => {
  const timeline = recorded([...RIDE, { kind: 'passengers', timeMs: 2000, vehicle: 7, passengers: [] }, teleport(2100, 1, 31, 0)]);
  const rider = trackOf(timeline, 1);
  assert.equal(timeline.entityPose(rider, 1999)?.x, 30);
  assert.equal(timeline.entityPose(rider, 2050)?.x, 30);
  assert.equal(timeline.entityPose(rider, 2050)?.riding, false);
  assert.equal(timeline.entityPose(rider, 2100)?.x, 31);
});

void test('a rider without a new position is held for one second only', () => {
  const timeline = recorded([...RIDE, { kind: 'passengers', timeMs: 2000, vehicle: 7, passengers: [] }]);
  const rider = trackOf(timeline, 1);
  assert.equal(timeline.entityPose(rider, 2999)?.x, 30);
  assert.equal(timeline.entityPose(rider, 3000)?.x, 0);
});

void test('a vehicle removed under its rider releases it where the ride ended', () => {
  const timeline = recorded([...RIDE, { kind: 'remove', timeMs: 2000, entityIds: [7] }]);
  const rider = trackOf(timeline, 1);
  assert.equal(rider.vehicle.at(2000), null);
  assert.equal(timeline.entityPose(rider, 2000)?.x, 30);
});

void test('a vehicle missing from a keyframe releases its rider too', () => {
  const timeline = recorded([...RIDE], [keyframe(2000, [targetEntity({ vehicle: 7 })])]);
  assert.equal(trackOf(timeline, 1).vehicle.at(2000), null);
  assert.equal(timeline.entityPose(trackOf(timeline, 1), 2000)?.x, 30);
});

void test('an item pickup leaves the item until it is removed', () => {
  const timeline = timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(5, 0) },
    { kind: 'pickup', timeMs: 1000, collected: 5, collector: 6 },
    { kind: 'remove', timeMs: 3000, entityIds: [5] },
  ]);
  const track = trackOf(timeline, 5);
  assert.ok(track.present(1000));
  assert.ok(track.present(2999));
  assert.ok(!track.present(3000));
});

void test('metadata and equipment merge over time', () => {
  const timeline = timelineOf([
    { kind: 'spawn', timeMs: 0, entity: entity(3, 0) },
    { kind: 'metadata', timeMs: 100, entityId: 3, metadata: { baby: true } },
    { kind: 'metadata', timeMs: 200, entityId: 3, metadata: { customName: 'Bob' } },
    { kind: 'equipment', timeMs: 300, entityId: 3, equipment: [{ slot: 'head', item: { item: 'minecraft:diamond_helmet', count: 1, enchanted: false, dyeColor: null, damage: 0, maxDamage: 0 } }] },
  ]);
  const track = trackOf(timeline, 3);
  assert.deepEqual(track.metadata.at(250), { baby: true, customName: 'Bob' });
  assert.equal(track.metadata.at(150)?.customName, undefined);
  assert.equal(track.equipment.at(400)?.head?.item, 'minecraft:diamond_helmet');
  assert.equal(track.equipment.at(250)?.head, undefined);
});

void test('chat components resolve colours, styles, translations and legacy codes', () => {
  const segments = formatChat(JSON.stringify({ translate: 'chat.type.text', with: [{ text: 'Steve', color: 'gold' }, 'hi §lthere'] }), (key) => (key === 'chat.type.text' ? '<%s> %s' : undefined));
  assert.deepEqual(segments.map((segment) => segment.text), ['<', 'Steve', '> ', 'hi ', 'there']);
  assert.equal(segments[1]?.color, '#ffaa00');
  assert.equal(segments[4]?.bold, true);
  assert.deepEqual(formatChat('plain', () => undefined).map((segment) => segment.text), ['plain']);
});

void test('hostile nested translations stop at the work budget', () => {
  for (const innermost of ['', 'a']) {
    let node: unknown = innermost;
    for (let depth = 0; depth < 15; depth++) node = { translate: 'x', fallback: '%1$s'.repeat(8), with: [node] };
    let translations = 0;
    const segments = formatChat(JSON.stringify(node), () => {
      translations += 1;
      assert.ok(translations <= CHAT_BUDGET.nodes);
      return undefined;
    });
    assert.ok(segments.length <= CHAT_BUDGET.segments);
    assert.ok(segments.reduce((sum, segment) => sum + segment.text.length, 0) <= CHAT_BUDGET.characters);
  }
});

void test('block changes in another world stay with that world cursor', () => {
  const timeline = timelineOf([
    { kind: 'block', timeMs: 1000, x: 1, y: 2, z: 3, state: 1 },
    { kind: 'dimension', timeMs: 1500, dimension: { world: 1, key: 'minecraft:the_nether', minY: 0, height: 256, hasSkyLight: false } },
    { kind: 'block', timeMs: 2000, x: 1, y: 2, z: 3, state: 2 },
  ], (world) => (world === 1 ? 2 : 0));
  const overworld = new BlockCursor(timeline.blocks, 0);
  const nether = new BlockCursor(timeline.blocks, 1);
  assert.deepEqual(overworld.moveTo(3000), [{ x: 1, y: 2, z: 3, state: 1 }]);
  assert.deepEqual(nether.moveTo(3000), [{ x: 1, y: 2, z: 3, state: 2 }]);
  assert.deepEqual(nether.moveTo(0), [{ x: 1, y: 2, z: 3, state: 2 }]);
  assert.deepEqual(overworld.moveTo(0), [{ x: 1, y: 2, z: 3, state: 0 }]);
  assert.equal(timeline.worldAt(1700), 1);
});

void test('dense markers collapse to a bounded number per kind', () => {
  const events: ReplayEventData[] = [];
  for (let index = 0; index < 50_000; index++) {
    events.push({ kind: 'block', timeMs: index / 5, x: index % 16, y: 0, z: 0, state: index % 2 });
    events.push({ kind: 'chat', timeMs: index / 5, chatKind: 'system', json: 'hi', senderUuid: null });
  }
  const timeline = timelineOf(events);
  const kinds = new Map<string, number>();
  for (const marker of timeline.markers) kinds.set(marker.kind, (kinds.get(marker.kind) ?? 0) + 1);
  for (const kind of ['block_place', 'block_break', 'chat']) assert.ok((kinds.get(kind) ?? 0) <= 600, kind);
  assert.equal(timeline.markers.at(-1)?.kind, 'capture');
  assert.equal(timeline.blocks.size, 50_000);
});

void test('timeline data survives a structured clone and validates', () => {
  const data = buildTimelineData(replay([
    { kind: 'spawn', timeMs: 0, entity: entity(9, 4) },
    { kind: 'player_info', timeMs: 0, player: { uuid: 'u', name: 'Steve', skin: { kind: 'hash', hash: 'abc' }, slim: false, gameMode: 'creative' } },
    { kind: 'target_inventory', timeMs: 10, replaceAll: true, slots: [{ slot: 36, item: { item: 'minecraft:diamond', count: 3, enchanted: false, dyeColor: null, damage: 0, maxDamage: 0 } }] },
    { kind: 'block', timeMs: 20, x: 0, y: 0, z: 0, state: 1 },
  ]), () => 0);
  const parsed = parseTimelineData(structuredClone(data));
  assert.ok(parsed !== null);
  assert.equal(parsed.tracks.length, 1);
  assert.equal(parseTimelineData({ ...data, tracks: [{ id: 'x' }] }), null);
  const track = data.tracks[0];
  for (const broken of [{ sampleWindowMs: 0 }, { sampleWindowMs: Infinity }, { deaths: Float64Array.of(1) }, { presence: Float64Array.of(1) }]) {
    assert.equal(parseTimelineData({ ...data, tracks: [{ ...track, ...broken }] }), null, Object.keys(broken).join(','));
  }
});

void test('a recorded health that is not a number still validates', () => {
  const data = buildTimelineData(replay([
    { kind: 'spawn', timeMs: 0, entity: entity(9, 4, { metadata: { health: Number.NaN } }) },
    health(10, Number.NaN),
  ]), () => 0);
  assert.ok(parseTimelineData(structuredClone(data)) !== null);
});

void test('target equipment is rebuilt only when the target snapshot changes', () => {
  const diamond = { item: 'minecraft:diamond', count: 3, enchanted: false, dyeColor: null, damage: 0, maxDamage: 0 };
  const timeline = timelineOf([
    { kind: 'target_inventory', timeMs: 10, replaceAll: true, slots: [{ slot: 36, item: diamond }] },
    { kind: 'target_slot', timeMs: 20, slot: 0 },
  ]);
  const before = timeline.targetEquipment(15);
  assert.equal(before.mainhand, undefined);
  const held = timeline.targetEquipment(25);
  assert.equal(held.mainhand?.item, 'minecraft:diamond');
  assert.equal(timeline.targetEquipment(30), held);
  assert.notEqual(timeline.targetEquipment(15), held);
});
