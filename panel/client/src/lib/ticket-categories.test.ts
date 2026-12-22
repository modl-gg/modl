import test from 'node:test';
import assert from 'node:assert/strict';
import {
  isReportCategory,
  offersAppealTools,
  ticketCategoryOfId,
  ticketCategoryOfName,
  ticketFormTitleKey,
  TICKET_CATEGORIES,
} from './ticket-categories.ts';

await test('only the canonical ids the backend sends are ticket categories', () => {
  for (const category of TICKET_CATEGORIES) {
    assert.equal(ticketCategoryOfId(category), category);
  }
  assert.equal(ticketCategoryOfId('player_report'), undefined);
  assert.equal(ticketCategoryOfId('staff'), undefined);
});

await test('stored and typed names resolve through the aliases the backend accepts', () => {
  assert.equal(ticketCategoryOfName('player_report'), 'player');
  assert.equal(ticketCategoryOfName('Chat_Report'), 'chat');
  assert.equal(ticketCategoryOfName('bug'), 'bug');
  assert.equal(ticketCategoryOfName('punishment_appeal'), 'appeal');
  assert.equal(ticketCategoryOfName('staff'), 'application');
  assert.equal(ticketCategoryOfName('apply'), 'application');
  assert.equal(ticketCategoryOfName('report'), undefined);
  assert.equal(ticketCategoryOfName('feedback'), undefined);
});

await test('player and chat reports are the report categories and only appeals get appeal tools', () => {
  assert.deepEqual(TICKET_CATEGORIES.filter(isReportCategory), ['player', 'chat']);
  assert.deepEqual(TICKET_CATEGORIES.filter(offersAppealTools), ['appeal']);
});

await test('a ticket of an unknown category gets the generic form title', () => {
  assert.equal(ticketFormTitleKey(undefined), 'playerTicket.completeTicket');
  assert.equal(ticketFormTitleKey('application'), 'playerTicket.staffApplication');
});
