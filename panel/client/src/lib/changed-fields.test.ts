import test from 'node:test';
import assert from 'node:assert/strict';

import { changedFields } from './changed-fields.ts';

interface EditedType {
  readonly name: string;
  readonly staffDescription: string;
  readonly points: number | null;
  readonly durations: { readonly first: { readonly value: number; readonly unit: string } };
  readonly tags: readonly string[];
}

const opened: EditedType = {
  name: 'Chat Abuse',
  staffDescription: 'Use for insults',
  points: 3,
  durations: { first: { value: 2, unit: 'days' } },
  tags: ['chat'],
};

await test('nothing is sent when nothing differs', () => {
  assert.deepEqual(changedFields(opened, { ...opened, durations: { first: { value: 2, unit: 'days' } }, tags: ['chat'] }), {});
});

await test('only the changed field is sent', () => {
  assert.deepEqual(changedFields(opened, { ...opened, name: 'Chat Offense' }), { name: 'Chat Offense' });
});

await test('a cleared text and a cleared value are changes', () => {
  assert.deepEqual(changedFields(opened, { ...opened, staffDescription: '', points: null }), { staffDescription: '', points: null });
});

await test('a change inside a nested value sends that whole value', () => {
  const durations = { first: { value: 3, unit: 'days' } };
  assert.deepEqual(changedFields(opened, { ...opened, durations }), { durations });
});
