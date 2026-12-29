import test from 'node:test';
import assert from 'node:assert/strict';

import { attachableTickets, isAttachableReport, type TicketSummary } from './attachable-tickets.ts';

const PLAYER = 'player-uuid';
const OTHER = 'other-uuid';

function ticket(overrides: Partial<TicketSummary>): TicketSummary {
  return { id: 'ticket-1', subject: 'Subject', type: 'chat', reportedPlayerUuid: PLAYER, locked: false, ...overrides };
}

await test('an open report against the player is attachable', () => {
  assert.equal(isAttachableReport(ticket({}), PLAYER), true);
  assert.deepEqual(attachableTickets([ticket({})], PLAYER), [{ id: 'ticket-1', subject: 'Subject', type: 'chat' }]);
});

await test('an appeal or support ticket by the player is not attachable', () => {
  assert.equal(isAttachableReport(ticket({ type: 'appeal', reportedPlayerUuid: undefined }), PLAYER), false);
  assert.equal(isAttachableReport(ticket({ type: 'support', reportedPlayerUuid: undefined }), PLAYER), false);
});

await test('a report the player filed against someone else is not attachable', () => {
  assert.equal(isAttachableReport(ticket({ reportedPlayerUuid: OTHER }), PLAYER), false);
});

await test('a locked report or a ticket without an id is not attachable', () => {
  assert.equal(isAttachableReport(ticket({ locked: true }), PLAYER), false);
  assert.equal(isAttachableReport(ticket({ id: undefined }), PLAYER), false);
});

await test('only attachable reports are listed and missing text becomes empty', () => {
  const tickets = [
    ticket({ id: 'report', subject: undefined, type: undefined }),
    ticket({ id: 'appeal', type: 'appeal', reportedPlayerUuid: undefined }),
    ticket({ id: 'filed', reportedPlayerUuid: OTHER }),
    ticket({ id: 'closed', locked: true }),
  ];
  assert.deepEqual(attachableTickets(tickets, PLAYER), [{ id: 'report', subject: '', type: '' }]);
});
