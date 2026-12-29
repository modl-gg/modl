import test from 'node:test';
import assert from 'node:assert/strict';

import {
  NO_TICKET_LINK_CHANGES,
  linkedTicketIds,
  withTicketAttached,
  withTicketDetached,
} from './ticket-link-changes.ts';

await test('a linked ticket that is detached and attached again is no change', () => {
  const detached = withTicketDetached(NO_TICKET_LINK_CHANGES, 'A');
  assert.deepEqual(detached, { added: [], removed: ['A'] });
  assert.deepEqual(withTicketAttached(detached, 'A'), NO_TICKET_LINK_CHANGES);
});

await test('a new ticket that is attached and detached again is no change', () => {
  const attached = withTicketAttached(NO_TICKET_LINK_CHANGES, 'B');
  assert.deepEqual(attached, { added: ['B'], removed: [] });
  assert.deepEqual(withTicketDetached(attached, 'B'), NO_TICKET_LINK_CHANGES);
});

await test('doing the same twice changes nothing more', () => {
  const attached = withTicketAttached(NO_TICKET_LINK_CHANGES, 'B');
  assert.deepEqual(withTicketAttached(attached, 'B'), attached);
  const detached = withTicketDetached(NO_TICKET_LINK_CHANGES, 'A');
  assert.deepEqual(withTicketDetached(detached, 'A'), detached);
});

await test('the linked tickets keep their order, end with the new ones, and name each ticket once', () => {
  const changes = withTicketAttached(withTicketAttached(withTicketDetached(NO_TICKET_LINK_CHANGES, 'A'), 'D'), 'C');
  assert.deepEqual(linkedTicketIds(['A', 'B', 'C'], changes), ['B', 'C', 'D']);
  assert.deepEqual(linkedTicketIds(['A', 'B'], NO_TICKET_LINK_CHANGES), ['A', 'B']);
});
