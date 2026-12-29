import test from 'node:test';
import assert from 'node:assert/strict';

import {
  HOMEPAGE_CARD_LIMITS,
  KNOWLEDGEBASE_LIMITS,
  PASSKEY_NAME_MAX_LENGTH,
  PUNISHMENT_TYPE_LIMITS,
  REPLAY_LABEL_LIMITS,
  ROLE_LIMITS,
  SERVER_NAME_MAX_LENGTH,
  TICKET_LABEL_LIMITS,
  WEBHOOK_LIMITS,
} from './limits.ts';
import { CREATOR_NAME_MAX_LENGTH, NOTE_TEXT_MAX_LENGTH } from '@/features/ticket/ticket-limits.ts';

await test('replay label limits come from the replay label request rules', () => {
  assert.deepEqual(REPLAY_LABEL_LIMITS, {
    players: 20,
    notesLength: 2000,
    confidence: { min: 0, max: 100 },
    rangesPerCheat: 50,
  });
});

await test('ticket label limits come from the ticket label settings rules', () => {
  assert.deepEqual(TICKET_LABEL_LIMITS, { labels: 100, nameLength: 64, descriptionLength: 512 });
});

await test('webhook limits come from the webhook settings rules', () => {
  assert.deepEqual(WEBHOOK_LIMITS, {
    urlLength: 512,
    botNameLength: 80,
    avatarUrlLength: 512,
    embedTitleLength: 256,
    embedDescriptionLength: 4096,
    embedFields: 25,
    fieldNameLength: 256,
    fieldValueLength: 1024,
  });
});

await test('role, knowledgebase, punishment type, and homepage card limits come from their request rules', () => {
  assert.deepEqual(ROLE_LIMITS, { nameLength: 64, descriptionLength: 256 });
  assert.deepEqual(KNOWLEDGEBASE_LIMITS, {
    categoryNameLength: 128,
    categoryDescriptionLength: 500,
    articleTitleLength: 256,
    articleContentLength: 50_000,
  });
  assert.deepEqual(PUNISHMENT_TYPE_LIMITS, { nameLength: 64, staffDescriptionLength: 2000, playerDescriptionLength: 2000 });
  assert.deepEqual(HOMEPAGE_CARD_LIMITS, { cards: 50, titleLength: 128, descriptionLength: 500, urlLength: 2048 });
});

await test('text limits come from the request rules that enforce them', () => {
  assert.equal(SERVER_NAME_MAX_LENGTH, 80);
  assert.equal(NOTE_TEXT_MAX_LENGTH, 4000);
  assert.equal(CREATOR_NAME_MAX_LENGTH, 16);
  assert.equal(PASSKEY_NAME_MAX_LENGTH, 128);
});
