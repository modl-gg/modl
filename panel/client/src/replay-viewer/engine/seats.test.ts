import test from 'node:test';
import assert from 'node:assert/strict';
import { seatOffset } from './seats.ts';

const ATTACHMENTS: readonly (readonly [vehicle: string, height: number])[] = [
  ['boat', 0.1875], ['oak_boat', 0.1875], ['oak_chest_boat', 0.1875], ['bamboo_raft', 0.5], ['bamboo_chest_raft', 0.5],
  ['minecart', 0.1875], ['chest_minecart', 0.1875], ['minecraft:horse', 1.44], ['donkey', 1.11], ['mule', 1.21],
  ['skeleton_horse', 1.32], ['pig', 0.87], ['llama', 1.37], ['spider', 0.77], ['strider', 1.7], ['camel', 2],
  ['ravager', 2.26], ['armor_stand', 1.975], ['player', 1.8], ['text_display', 0], ['unknown_mob', 1],
];

void test('every vehicle family has its seat height', () => {
  for (const [vehicle, height] of ATTACHMENTS) assert.equal(seatOffset(vehicle, 'cow'), height, vehicle);
});

void test('players and undead riders sit lower', () => {
  assert.ok(Math.abs(seatOffset('oak_boat', 'minecraft:player') - (0.1875 - 0.6)) < 1e-9);
  assert.ok(Math.abs(seatOffset('spider', 'minecraft:skeleton') - (0.77 - 0.7)) < 1e-9);
});
