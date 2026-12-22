import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { isPlayerName, PLAYER_NAME_PATTERN } from './player-names.ts';

const TICKET_PROTO = fileURLToPath(new URL('../../../../proto/proto/modl/v1/ticket.proto', import.meta.url));

await test('the player name rule is the one the proto enforces', () => {
  const protoPatterns = [...readFileSync(TICKET_PROTO, 'utf8').matchAll(/pattern: "(\^\(\[A-Za-z0-9_\][^"]*)"/g)].map((match) => match[1]);

  assert.notEqual(protoPatterns.length, 0);
  for (const protoPattern of protoPatterns) {
    assert.equal(PLAYER_NAME_PATTERN.source, protoPattern);
  }
});

await test('Java and Bedrock names pass and anything else is refused', () => {
  for (const name of ['Steve', 'a', 'Steve_1234567890', '.Bedrock', '*Bedrock', '+Bedrock', '.abcdefghijklmno']) {
    assert.equal(isPlayerName(name), true, name);
  }
  for (const name of ['', 'Steve 2', 'Steve_12345678901', '.abcdefghijklmnop', '..Steve', '-Steve', 'Ste*ve']) {
    assert.equal(isPlayerName(name), false, name);
  }
});
