import test from 'node:test';
import assert from 'node:assert/strict';

import { applyDraft, type Orderable } from './draft-order.ts';

const items: readonly Orderable[] = [
  { id: 'rules', ordinal: 0 },
  { id: 'guides', ordinal: 1 },
  { id: 'news', ordinal: 2 },
];

const idsOf = (ordered: readonly Orderable[]) => ordered.map((item) => item.id);

await test('without a draft the saved order stays', () => {
  assert.deepEqual(applyDraft(items, null), items);
});

await test('a draft decides the order', () => {
  assert.deepEqual(idsOf(applyDraft(items, ['news', 'rules', 'guides'])), ['news', 'rules', 'guides']);
});

await test('an item created after the draft goes last', () => {
  assert.deepEqual(idsOf(applyDraft(items, ['guides', 'rules'])), ['guides', 'rules', 'news']);
});

await test('an item removed after the draft disappears', () => {
  assert.deepEqual(idsOf(applyDraft(items.slice(0, 2), ['news', 'guides', 'rules'])), ['guides', 'rules']);
});
