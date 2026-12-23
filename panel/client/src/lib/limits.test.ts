import test from 'node:test';
import assert from 'node:assert/strict';

import {
  CREATOR_NAME_MAX_LENGTH,
  NOTE_TEXT_MAX_LENGTH,
  REPLAY_LABEL_LIMITS,
  SERVER_NAME_MAX_LENGTH,
  TICKET_LABEL_LIMITS,
} from './limits.ts';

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

await test('text limits come from the request rules that enforce them', () => {
  assert.equal(SERVER_NAME_MAX_LENGTH, 80);
  assert.equal(NOTE_TEXT_MAX_LENGTH, 4000);
  assert.equal(CREATOR_NAME_MAX_LENGTH, 16);
});
