import test from 'node:test';
import assert from 'node:assert/strict';
import type { ReplayPlayerInfo } from '../../engine/replay-player.ts';
import { sameTabRows, tabGrid, tabRows } from './tab-rows.ts';

function info(uuid: string, name: string, overrides: Partial<ReplayPlayerInfo> = {}): ReplayPlayerInfo {
  return {
    entityId: 1,
    uuid,
    name,
    skin: null,
    slim: false,
    isTarget: false,
    present: true,
    health: 20,
    maxHealth: 20,
    absorption: null,
    food: 20,
    saturation: 5,
    armor: 0,
    xpLevel: 0,
    xpProgress: 0,
    selectedSlot: 0,
    inventory: [],
    mainHand: null,
    offhand: null,
    armorSlots: { head: null, chest: null, legs: null, feet: null },
    effects: [],
    gamemode: null,
    hardcore: false,
    ...overrides,
  };
}

await test('tab rows list the target first, then present players by name', () => {
  const rows = tabRows([info('c', 'Cara', { present: false }), info('b', 'Bob'), info('a', 'Zed', { isTarget: true, entityId: -1 })]);
  assert.deepEqual(rows.map((row) => row.uuid), ['a', 'b', 'c']);
  assert.equal(rows[0]?.entityId, null);
});

await test('fields that are not drawn never count as a change', () => {
  const before = tabRows([info('a', 'Alex', { food: 20, xpLevel: 1 })]);
  assert.equal(sameTabRows(before, tabRows([info('a', 'Alex', { food: 3, xpLevel: 9, health: 19.5 })])), true);
  assert.equal(sameTabRows(before, tabRows([info('a', 'Alex', { health: 19 })])), false);
  assert.equal(sameTabRows(before, tabRows([info('a', 'Alex', { present: false })])), false);
  assert.equal(sameTabRows(before, []), false);
});

await test('a new skin image changes the row and the same one does not', () => {
  const png = new Uint8Array([1, 2, 3]);
  const row = (id: string) => tabRows([info('a', 'Alex', { skin: { kind: 'image', id, png } })]);
  assert.equal(sameTabRows(row('one'), row('one')), true);
  assert.equal(sameTabRows(row('one'), row('two')), false);
  assert.equal(sameTabRows(row('one'), tabRows([info('a', 'Alex')])), false);
});

await test('a narrow list keeps one column and scrolls', () => {
  const grid = tabGrid({ count: 60, entryWidth: 115, maxWidth: 191, maxHeight: 340 });
  assert.deepEqual(grid, { columns: 1, perColumn: 60, width: 117, contentHeight: 541, visibleHeight: 340 });
});

await test('a wide list opens a second column after twenty rows', () => {
  const grid = tabGrid({ count: 40, entryWidth: 115, maxWidth: 600, maxHeight: 340 });
  assert.equal(grid.columns, 2);
  assert.equal(grid.perColumn, 20);
  assert.equal(grid.visibleHeight, grid.contentHeight);
});

await test('one row makes one column of its own height', () => {
  assert.deepEqual(tabGrid({ count: 1, entryWidth: 50, maxWidth: 600, maxHeight: 340 }), { columns: 1, perColumn: 1, width: 52, contentHeight: 10, visibleHeight: 10 });
});
