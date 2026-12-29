import test from 'node:test';
import assert from 'node:assert/strict';
import { armorAssets } from './armor-assets.ts';

void test('the turtle shell uses the turtle_scute equipment asset and the turtle armor layer', () => {
  assert.deepEqual(armorAssets('minecraft:turtle_helmet'), { equipment: 'turtle_scute', legacy: 'turtle' });
});

void test('golden armor maps to the gold assets', () => {
  assert.deepEqual(armorAssets('minecraft:golden_chestplate'), { equipment: 'gold', legacy: 'gold' });
  assert.deepEqual(armorAssets('gold_helmet'), { equipment: 'gold', legacy: 'gold' });
});

void test('other armor materials map to themselves', () => {
  assert.deepEqual(armorAssets('minecraft:leather_boots'), { equipment: 'leather', legacy: 'leather' });
  assert.deepEqual(armorAssets('minecraft:copper_helmet'), { equipment: 'copper', legacy: 'copper' });
  assert.deepEqual(armorAssets('minecraft:netherite_leggings'), { equipment: 'netherite', legacy: 'netherite' });
});

void test('items that are not armor have no armor assets', () => {
  assert.equal(armorAssets('minecraft:diamond_sword'), null);
  assert.equal(armorAssets('minecraft:turtle_chestplate'), null);
  assert.equal(armorAssets('minecraft:elytra'), null);
});
