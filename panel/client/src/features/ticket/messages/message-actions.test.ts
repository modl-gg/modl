import assert from 'node:assert/strict';
import test from 'node:test';
import { linkedMessageId, messageLink, withQuote } from './message-actions.ts';

await test('a message link opens the ticket at that message', () => {
  const link = messageLink('https://modl.example.com', '#CHAT-42', 'a b/1');
  assert.equal(link, 'https://modl.example.com/panel/tickets/ID-CHAT-42?view=conversation#message-a%20b%2F1');
  assert.equal(linkedMessageId(new URL(link).hash), 'a b/1');
});

await test('any other address part names no message', () => {
  assert.equal(linkedMessageId(''), undefined);
  assert.equal(linkedMessageId('#replay'), undefined);
  assert.equal(linkedMessageId('#message-'), undefined);
  assert.equal(linkedMessageId('#message-%'), undefined);
});

await test('a quote goes below what is already typed and leaves room for the answer', () => {
  assert.equal(withQuote('', 'first\n\nsecond', 100), '> first\n>\n> second\n\n');
  assert.equal(withQuote('hi there ', 'still broken', 100), 'hi there\n\n> still broken\n\n');
});

await test('quoting an answer leaves out what it quoted itself', () => {
  assert.equal(withQuote('', '> still broken\n\nfixed now', 100), '> fixed now\n\n');
});

await test('a quote never makes the reply longer than allowed', () => {
  assert.equal(withQuote('', 'abcdefghij', 10), '> abcde…\n\n');
  assert.equal(withQuote('my answer END!', 'abcdefghij', 20), 'my answer END!');
});
