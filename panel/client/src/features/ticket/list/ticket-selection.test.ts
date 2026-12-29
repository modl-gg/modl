import test from 'node:test';
import assert from 'node:assert/strict';
import { allSelected } from './ticket-selection.ts';

await test('an empty page is never all selected', () => {
  assert.equal(allSelected([], new Set()), false);
  assert.equal(allSelected([], new Set(['T-1'])), false);
});

await test('every visible ticket selected counts as all selected', () => {
  assert.equal(allSelected(['T-1', 'T-2'], new Set(['T-2', 'T-1'])), true);
});

await test('the same number of selected tickets from another page is not all selected', () => {
  assert.equal(allSelected(['T-3', 'T-4'], new Set(['T-1', 'T-2'])), false);
});

await test('a selection that covers the page and more counts as all selected', () => {
  assert.equal(allSelected(['T-1', 'T-2'], new Set(['T-1', 'T-2', 'T-9'])), true);
});

await test('a partly selected page is not all selected', () => {
  assert.equal(allSelected(['T-1', 'T-2'], new Set(['T-1'])), false);
});
