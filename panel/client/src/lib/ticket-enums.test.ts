import test from 'node:test';
import assert from 'node:assert/strict';

import { deriveAppealStatus, isClosedTicketStatus, normalizeAppealStatus, normalizeTicketStatus } from './ticket-enums.ts';

await test('canonical ticket statuses and their enum names map to themselves', () => {
  assert.equal(normalizeTicketStatus('unfinished'), 'unfinished');
  assert.equal(normalizeTicketStatus('OPEN'), 'open');
  assert.equal(normalizeTicketStatus(' Closed '), 'closed');
  assert.equal(isClosedTicketStatus('CLOSED'), true);
});

await test('unknown ticket statuses fall back to open', () => {
  for (const value of ['constructor', 'toString', '__proto__', 'resolved', '', null, undefined]) {
    assert.equal(normalizeTicketStatus(value), 'open', String(value));
  }
});

await test('canonical appeal statuses and their enum names map to themselves', () => {
  assert.equal(normalizeAppealStatus('open'), 'open');
  assert.equal(normalizeAppealStatus('UNDER_REVIEW'), 'under_review');
  assert.equal(normalizeAppealStatus('Under Review'), 'under_review');
  assert.equal(normalizeAppealStatus('pending-player-response'), 'pending_player_response');
  assert.equal(normalizeAppealStatus('APPROVED'), 'approved');
  assert.equal(normalizeAppealStatus('rejected'), 'rejected');
  assert.equal(normalizeAppealStatus('closed'), 'closed');
});

await test('unknown appeal statuses fall back to open', () => {
  for (const value of ['constructor', 'hasOwnProperty', 'denied', '', null, undefined]) {
    assert.equal(normalizeAppealStatus(value), 'open', String(value));
  }
});

await test('a terminal workflow status wins over the ticket status', () => {
  assert.equal(deriveAppealStatus('approved', 'open'), 'approved');
  assert.equal(deriveAppealStatus('REJECTED', 'closed'), 'rejected');
});

await test('a closed ticket closes an appeal that is still in progress', () => {
  assert.equal(deriveAppealStatus('under_review', 'closed'), 'closed');
  assert.equal(deriveAppealStatus('', 'closed'), 'closed');
});

await test('an open ticket shows the workflow status, or the ticket status without one', () => {
  assert.equal(deriveAppealStatus('pending_player_response', 'open'), 'pending_player_response');
  assert.equal(deriveAppealStatus('', 'open'), 'open');
  assert.equal(deriveAppealStatus(null, 'unfinished'), 'open');
});
