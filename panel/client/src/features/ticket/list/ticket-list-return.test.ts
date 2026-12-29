import test from 'node:test';
import assert from 'node:assert/strict';

import { OPENED_FROM_TICKET_LIST, openedFromTicketList } from './ticket-list-return.ts';

await test('only the state written by the ticket list leads back to it', () => {
  assert.equal(openedFromTicketList(OPENED_FROM_TICKET_LIST), true);
  assert.equal(openedFromTicketList({ modlMediaDialog: true }), false);
  assert.equal(openedFromTicketList(null), false);
  assert.equal(openedFromTicketList(undefined), false);
  assert.equal(openedFromTicketList('modlTicketList'), false);
});
