import assert from 'node:assert/strict';
import test from 'node:test';
import { sameStaffName, staffNameKey } from './staff-name-key.ts';

await test('staff names fold only ascii capitals, like the backend key', () => {
  assert.equal(staffNameKey('Bob'), 'bob');
  assert.equal(staffNameKey('Émile'), 'Émile');
  assert.notEqual(staffNameKey('Émile'), staffNameKey('émile'));
});

await test('an empty name never matches', () => {
  assert.equal(sameStaffName('', ''), false);
  assert.equal(sameStaffName('Bob', 'bob'), true);
});
