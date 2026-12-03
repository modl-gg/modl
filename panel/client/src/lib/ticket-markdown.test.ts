import test from 'node:test';
import assert from 'node:assert/strict';
import { formatChatMessagesSection, formatChatTimestamp, processMarkdownContent } from './ticket-markdown.ts';

const UNKNOWN = 'Unknown';
const SENT_AT = 1_700_000_000_000;

function backendTicketContent(): string {
  return [
    '**Description:** Player was spamming',
    '',
    '**Chat Messages:**',
    `\`[${String(SENT_AT)}]\` **Steve**: hello there`,
    '`[Unknown time]` **Alex**: second',
    '',
    '**Server:** Lobby',
    '',
    '**What happened?** He was rude',
  ].join('\n');
}

await test('the chat section of backend ticket content ends at the blank line before the form fields', () => {
  const formatted = formatChatMessagesSection(backendTicketContent(), UNKNOWN);

  assert.equal(formatted, [
    '**Description:** Player was spamming',
    '',
    `**Chat Messages:**  \n[${new Date(SENT_AT).toLocaleString()}] **Steve**: hello there  \n[${UNKNOWN}] **Alex**: second`,
    '',
    '**Server:** Lobby',
    '',
    '**What happened?** He was rude',
  ].join('\n'));
});

await test('chat timestamps are epoch millis, ISO dates, or unknown', () => {
  assert.equal(formatChatTimestamp(String(SENT_AT), UNKNOWN), new Date(SENT_AT).toLocaleString());
  assert.equal(formatChatTimestamp(SENT_AT, UNKNOWN), new Date(SENT_AT).toLocaleString());
  assert.equal(formatChatTimestamp('2026-01-01T00:00:00Z', UNKNOWN), new Date('2026-01-01T00:00:00Z').toLocaleString());
  assert.equal(formatChatTimestamp('Unknown time', UNKNOWN), UNKNOWN);
  assert.equal(formatChatTimestamp(undefined, UNKNOWN), UNKNOWN);
});

await test('chat lines stored as JSON are still formatted', () => {
  const content = `**Chat Messages:**\n{"username":"Steve","message":"hi","timestamp":${String(SENT_AT)}}`;

  assert.equal(formatChatMessagesSection(content, UNKNOWN), `**Chat Messages:**  \n[${new Date(SENT_AT).toLocaleString()}] **Steve**: hi`);
});

await test('the chat section still ends at a bold label line', () => {
  const content = '**Chat Messages:**\n`[x]` **Steve**: hi\n**Reporter**: Alex';

  assert.equal(formatChatMessagesSection(content, UNKNOWN), `**Chat Messages:**  \n[${UNKNOWN}] **Steve**: hi\n**Reporter**: Alex`);
});

await test('only speakers of chat lines are marked as players', () => {
  const content = '**Note**: check this\n\n**Chat Messages:**\n`[x]` **Steve**: hi **Alex**: there\n\n**Server:** Lobby';

  assert.equal(
    processMarkdownContent(content, false, UNKNOWN),
    `**Note**: check this\n\n**Chat Messages:**  \n[${UNKNOWN}] **[PLAYER:Steve]**: hi \\*\\*Alex\\*\\*: there\n\n**Server:** Lobby`,
  );
});

await test('bold labels outside a chat section are never marked as players', () => {
  const content = '**Note**: staff only\n**Bob**: replied';

  assert.equal(processMarkdownContent(content, false, UNKNOWN), content);
});

await test('chat speakers stay plain when clickable players are disabled', () => {
  const content = '**Chat Messages:**\n`[x]` **Steve**: hi';

  assert.equal(processMarkdownContent(content, true, UNKNOWN), `**Chat Messages:**  \n[${UNKNOWN}] **Steve**: hi`);
});
