import test from 'node:test';
import assert from 'node:assert/strict';
import type { EntitySnapshotData, ParsedReplay, ReplayEventData, SkinSource } from '../format/replay-model.ts';
import { buildTimelineData } from './build-timeline.ts';
import { PlayerSnapshots } from './player-snapshots.ts';
import type { ReplayPlayerInfo } from './replay-player.ts';
import { ReplayTimeline } from './replay-timeline.ts';

function playerSpawn(entityId: number, uuid: string, timeMs = 0): ReplayEventData {
  const entity: EntitySnapshotData = { entityId, type: 'minecraft:player', uuid, x: 0, y: 64, z: 0, yaw: 0, pitch: 0, headYaw: 0, onGround: true, metadata: {}, equipment: [], effects: [], vehicle: null };
  return { kind: 'spawn', timeMs, entity };
}

function playerInfo(uuid: string, name: string, skin: SkinSource | null = null): ReplayEventData {
  return { kind: 'player_info', timeMs: 0, player: { uuid, name, skin, slim: false, gameMode: null } };
}

function playersAt(time: number, events: ReplayEventData[]): ReplayPlayerInfo[] {
  const replay: ParsedReplay = {
    header: {
      formatVersion: 5, minecraftVersion: '26.1.2', dimension: 'minecraft:overworld', minY: -64, height: 384, startEpochMs: 0, durationMs: 10000,
      targetUuid: 'target', targetName: 'Alex', targetEntityId: 1, hardcore: false, lightRecorded: false, radiusBlocks: 64,
    },
    palette: [{ name: 'air', properties: {} }],
    biomeKeys: [],
    worlds: new Map(),
    keyframes: [],
    events,
  };
  return new PlayerSnapshots(new ReplayTimeline(buildTimelineData(replay, () => 0)), false).at(time);
}

void test('a target without player info shows the name of the header and another player its UUID', () => {
  const players = playersAt(0, [playerSpawn(1, 'target'), playerSpawn(2, 'other')]);
  assert.deepEqual(players.map((player) => [player.name, player.isTarget]), [['Alex', true], ['other', false]]);
});

void test('a recorded name wins and an empty one does not', () => {
  assert.equal(playersAt(0, [playerSpawn(1, 'target'), playerInfo('target', 'Renamed')])[0]?.name, 'Renamed');
  assert.equal(playersAt(0, [playerSpawn(1, 'target'), playerInfo('target', '')])[0]?.name, 'Alex');
});

void test('a recorded skin image reaches the player', () => {
  const skin: SkinSource = { kind: 'image', id: 'one', png: new Uint8Array([1, 2, 3]) };
  assert.deepEqual(playersAt(0, [playerSpawn(1, 'target'), playerInfo('target', 'Alex', skin)])[0]?.skin, skin);
});

void test('a player who comes back under another entity id is followed by the id of that time', () => {
  const events: ReplayEventData[] = [playerSpawn(5, 'other'), { kind: 'remove', timeMs: 1000, entityIds: [5] }, playerSpawn(6, 'other', 2000)];
  assert.deepEqual(playersAt(500, events).map((player) => [player.entityId, player.present]), [[5, true]]);
  assert.deepEqual(playersAt(1500, events).map((player) => [player.entityId, player.present]), [[5, false]]);
  assert.deepEqual(playersAt(2500, events).map((player) => [player.entityId, player.present]), [[6, true]]);
});
