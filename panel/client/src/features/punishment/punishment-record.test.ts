import assert from 'node:assert/strict';
import test from 'node:test';
import { punishmentRecordOf } from './punishment-record.ts';

const NOW = Date.parse('2026-12-31T12:00:00Z');
const day = (number: number) => `2026-12-${String(number).padStart(2, '0')}T12:00:00Z`;

await test('active and waiting punishments count apart from past ones and are opened first', () => {
  assert.deepEqual(punishmentRecordOf([
    { id: 'expired', issued: day(20), started: day(20), active: true, expires: day(21) },
    { id: 'ban', issued: day(10), started: day(10), active: true, expires: null },
    { id: 'waiting', issued: day(12), started: null, active: true },
    { id: 'pardoned', issued: day(30), started: day(30), active: true, modifications: [{ type: 'MANUAL_PARDON', date: day(30) }] },
  ], { all: 4, current: 2 }, NOW), { active: 2, past: 2, newestId: 'waiting' });
});

await test('without an active punishment the newest one is opened', () => {
  assert.deepEqual(punishmentRecordOf([
    { id: 'old', issued: day(1), started: day(1), active: false },
    { id: 'new', issued: day(2), started: day(2), active: false },
  ], { all: 2, current: 0 }, NOW), { active: 0, past: 2, newestId: 'new' });
  assert.deepEqual(punishmentRecordOf([], { all: 0, current: 0 }, NOW), { active: 0, past: 0, newestId: undefined });
});

await test('punishments that are not loaded yet are counted too', () => {
  const ban = { id: 'ban', issued: day(3), started: day(3), active: true };
  const old = { id: 'old', issued: day(1), started: day(1), active: false };
  assert.deepEqual(punishmentRecordOf([ban, old], { all: 250, current: 1 }, NOW), { active: 1, past: 249, newestId: 'ban' });
  assert.deepEqual(punishmentRecordOf([ban], { all: 250, current: 120 }, NOW), { active: 120, past: 130, newestId: 'ban' });
});
