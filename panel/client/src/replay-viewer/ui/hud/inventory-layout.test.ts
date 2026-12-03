import test from 'node:test';
import assert from 'node:assert/strict';
import type { ReplayPlayerInfo } from '../../engine/ReplayPlayer';
import { inventoryContents, sameInventoryContents, TOOLTIP_OFFSET, tooltipContentLeft } from './inventory-layout.ts';

function holder(overrides: Partial<ReplayPlayerInfo>): ReplayPlayerInfo {
  return {
    entityId: 7,
    uuid: 'a',
    name: 'Armored',
    skinHash: null,
    slim: false,
    isTarget: true,
    present: true,
    health: 20,
    maxHealth: 20,
    absorption: 0,
    food: 20,
    saturation: 5,
    armor: 0,
    xpLevel: 0,
    xpProgress: 0,
    selectedSlot: 0,
    inventory: [{ slot: 9, item: 'minecraft:diamond', count: 3, enchanted: false }],
    mainHand: null,
    offhand: null,
    armorSlots: { head: null, chest: null, legs: null, feet: null },
    effects: [],
    gamemode: 'survival',
    hardcore: false,
    ...overrides,
  };
}

await test('inventory contents change only with what the screen draws', () => {
  const before = inventoryContents(holder({}), true);
  assert.equal(sameInventoryContents(before, inventoryContents(holder({ health: 3, food: 1 }), true)), true);
  assert.equal(sameInventoryContents(before, inventoryContents(holder({ inventory: [{ slot: 9, item: 'minecraft:diamond', count: 4, enchanted: false }] }), true)), false);
  assert.equal(sameInventoryContents(before, inventoryContents(holder({ offhand: { slot: 40, item: 'minecraft:shield', count: 1, enchanted: false } }), true)), false);
  assert.equal(sameInventoryContents(before, inventoryContents(holder({}), false)), false);
});

await test('item tooltips stay right of the cursor when they fit', () => {
  const bounds = { left: -400, right: 184 };
  assert.equal(tooltipContentLeft(40, 60, bounds), 40 + TOOLTIP_OFFSET);
});

await test('item tooltips flip left of the cursor at the right edge of the frame', () => {
  const bounds = { left: -400, right: 184 };
  assert.equal(tooltipContentLeft(160, 60, bounds), 160 - TOOLTIP_OFFSET - 60);
});

await test('a flipped tooltip never crosses the left edge of the frame', () => {
  const bounds = { left: -2, right: 184 };
  assert.equal(tooltipContentLeft(100, 170, bounds), 2);
});
