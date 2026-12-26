import test from 'node:test';
import assert from 'node:assert/strict';

import { assignableStaffNames, bulkTicketActions, MAX_TICKET_ASSIGNEES } from './ticket-bulk-actions.ts';

await test('the bulk assignee limit matches the ticket assignee limit of the server', () => {
  assert.equal(MAX_TICKET_ASSIGNEES, 20);
});

await test('an open invitation is not offered as an assignee', () => {
  assert.deepEqual(assignableStaffNames([
    { kind: 'active', username: 'Amy' },
    { kind: 'invitation', username: '' },
  ]), ['Amy']);
});

function holding(...granted: string[]) {
  return (permission: string) => granted.includes(permission);
}

await test('a staff member who cannot use the bulk route sees no bulk action', () => {
  assert.deepEqual(bulkTicketActions(holding('ticket.view.all', 'ticket.reply.all', 'ticket.manage.tags')),
    { changeStatus: false, label: false, assign: false });
});

await test('bulk labels also need the tag permission', () => {
  assert.deepEqual(bulkTicketActions(holding('ticket.close.all', 'ticket.reply.all')), { changeStatus: true, label: false, assign: true });
  assert.deepEqual(bulkTicketActions(holding('ticket.close.all', 'ticket.reply.all', 'ticket.manage.tags')),
    { changeStatus: true, label: true, assign: true });
});

await test('bulk assignment also needs the reply permission', () => {
  assert.deepEqual(bulkTicketActions(holding('ticket.close.all')), { changeStatus: true, label: false, assign: false });
});
