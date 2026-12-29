import test from 'node:test';
import assert from 'node:assert/strict';

import { closingActionOf, senderTypeOfReplyType } from './ticket-reply-kind.ts';

await test('staff and system reply types keep their sender type', () => {
  assert.equal(senderTypeOfReplyType('staff'), 'staff');
  assert.equal(senderTypeOfReplyType('system'), 'system');
});

await test('every other reply type is a user message', () => {
  assert.equal(senderTypeOfReplyType('user'), 'user');
  assert.equal(senderTypeOfReplyType('player'), 'user');
  assert.equal(senderTypeOfReplyType(''), 'user');
});

await test('replies without an action, comments, and reopens do not close the ticket', () => {
  assert.equal(closingActionOf(''), undefined);
  assert.equal(closingActionOf('Comment'), undefined);
  assert.equal(closingActionOf('Reopen'), undefined);
});

await test('a close or any other action is the closing action', () => {
  assert.equal(closingActionOf('Close'), 'Close');
  assert.equal(closingActionOf('report_accepted'), 'report_accepted');
});
