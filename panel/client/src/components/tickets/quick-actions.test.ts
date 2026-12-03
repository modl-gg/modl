import test from 'node:test';
import assert from 'node:assert/strict';

import type { QuickResponseAction, QuickResponseSettings } from '@proto/modl/v1/settings_pb.ts';
import { isReduceAction, quickActionsFor } from './quick-actions.ts';

function action(name: string, closeTicket: boolean, appealAction = ''): QuickResponseAction {
  return { $typeName: 'modl.v1.QuickResponseAction', id: name, name, message: name, closeTicket, appealAction };
}

const SETTINGS: QuickResponseSettings = {
  $typeName: 'modl.v1.QuickResponseSettings',
  categories: [
    {
      $typeName: 'modl.v1.QuickResponseCategory',
      id: 'appeals',
      name: 'Appeals',
      ticketTypes: ['appeal'],
      actions: [
        action('Pardon', true, 'pardon'),
        action('Reject', true, 'reject'),
        action('Resolved', true),
        action('Need more info', false),
      ],
    },
  ],
};

function namesFor(mayClose: boolean): string[] {
  return quickActionsFor(SETTINGS, 'appeal', () => true, mayClose).map((quickAction) => quickAction.name);
}

await test('closing actions without an appeal decision need the close permission', () => {
  assert.deepEqual(namesFor(false), ['Pardon', 'Reject', 'Need more info']);
});

await test('staff who may close tickets see every action', () => {
  assert.deepEqual(namesFor(true), ['Pardon', 'Reject', 'Resolved', 'Need more info']);
});

await test('appeal decisions still follow the decision permission', () => {
  const names = quickActionsFor(SETTINGS, 'appeal', (decision) => decision !== 'pardon', true)
    .map((quickAction) => quickAction.name);

  assert.deepEqual(names, ['Reject', 'Resolved', 'Need more info']);
});

await test('only an action with the reduce decision asks for a reduced duration', () => {
  assert.equal(isReduceAction(action('Reduce', true, 'reduce')), true);
  assert.equal(isReduceAction(action('Reduce the ban', true)), false);
  assert.equal(isReduceAction(undefined), false);
});
