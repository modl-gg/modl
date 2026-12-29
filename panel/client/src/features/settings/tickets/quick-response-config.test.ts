import test from 'node:test';
import assert from 'node:assert/strict';

import type { QuickResponseAction, QuickResponseCategory, QuickResponsesConfiguration } from '@/features/ticket/quick-responses.ts';
import {
  movedAction,
  movedCategory,
  upsertedAction,
  upsertedCategory,
  withoutAction,
  withoutCategory,
} from './quick-response-config.ts';

function action(id: string, order: number): QuickResponseAction {
  return { id, name: id, message: id, order };
}

function category(id: string, order: number, actions: QuickResponseAction[] = []): QuickResponseCategory {
  return { id, name: id, ticketTypes: ['support'], actions, order };
}

function orders(items: readonly { id: string; order: number }[]): [string, number][] {
  return items.map((item): [string, number] => [item.id, item.order]);
}

const FOUR_CATEGORIES: QuickResponsesConfiguration = {
  categories: [category('a', 0), category('b', 1), category('c', 2), category('d', 3)],
};

await test('a category added after deletions is ordered last', () => {
  const trimmed = withoutCategory(withoutCategory(FOUR_CATEGORIES, 'a'), 'b');
  const added = upsertedCategory(trimmed, { id: 'e', name: 'e', ticketTypes: ['support'], actions: [] });

  assert.deepEqual(orders(added.categories), [['c', 0], ['d', 1], ['e', 2]]);
});

await test('an edited category keeps its place', () => {
  const edited = upsertedCategory(FOUR_CATEGORIES, { id: 'b', name: 'renamed', ticketTypes: ['appeal'], actions: [] });

  assert.deepEqual(orders(edited.categories), [['a', 0], ['b', 1], ['c', 2], ['d', 3]]);
  assert.equal(edited.categories[1]?.name, 'renamed');
});

await test('an action added after deletions is ordered last', () => {
  const full = category('a', 0, [action('w', 0), action('x', 1), action('y', 2), action('z', 3)]);
  const trimmed = withoutAction(withoutAction(full, 'w'), 'x');
  const added = upsertedAction(trimmed, { id: 'n', name: 'n', message: 'n' });

  assert.deepEqual(orders(added.actions), [['y', 0], ['z', 1], ['n', 2]]);
});

await test('moves keep the order equal to the position', () => {
  assert.deepEqual(orders(movedCategory(FOUR_CATEGORIES, 3, 0).categories), [['d', 0], ['a', 1], ['b', 2], ['c', 3]]);
  const full = category('a', 0, [action('x', 5), action('y', 9)]);
  assert.deepEqual(orders(movedAction(full, 1, 0).actions), [['y', 0], ['x', 1]]);
});
