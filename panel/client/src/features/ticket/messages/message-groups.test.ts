import assert from 'node:assert/strict';
import test from 'node:test';
import { groupMessages } from './message-groups.ts';

const MINUTE = 60_000;

function message(sender: string, minute: number, change: { staff?: boolean; closedAs?: string } = {}) {
  return { sender, senderType: 'user', staff: change.staff ?? false, created: minute * MINUTE, closedAs: change.closedAs };
}

function sizesOf(messages: ReturnType<typeof message>[]): number[] {
  return groupMessages(messages).map(({ following }) => following.length + 1);
}

await test('messages one person sends in a row form one group', () => {
  assert.deepEqual(sizesOf([message('byteful', 0), message('byteful', 1), message('tigerbong', 2), message('byteful', 3)]), [2, 1, 1]);
});

await test('a group goes on while each message follows the one before it within minutes', () => {
  assert.deepEqual(sizesOf([message('byteful', 0), message('byteful', 6), message('byteful', 12), message('byteful', 19)]), [3, 1]);
});

await test('the same name as player and as staff stays apart', () => {
  assert.deepEqual(sizesOf([message('byteful', 0), message('byteful', 1, { staff: true })]), [1, 1]);
});

await test('a message that closed the ticket starts its own group, so its badge shows', () => {
  assert.deepEqual(sizesOf([message('byteful', 0), message('byteful', 1, { closedAs: 'Close' }), message('byteful', 2)]), [1, 2]);
});
