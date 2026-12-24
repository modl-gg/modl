import test from 'node:test';
import assert from 'node:assert/strict';
import { connectionWrite } from './connection-write.ts';

await test('an accepted warning alone saves only the acknowledgement of an existing connection', () => {
  const unchanged = { connectionChanged: false, needsAcknowledgement: true, accepted: true, connectionExists: true };
  assert.equal(connectionWrite(unchanged), 'acknowledgement');
  assert.equal(connectionWrite({ ...unchanged, accepted: false }), 'none');
  assert.equal(connectionWrite({ ...unchanged, connectionExists: false }), 'none');
  assert.equal(connectionWrite({ ...unchanged, needsAcknowledgement: false }), 'none');
  assert.equal(connectionWrite({ ...unchanged, connectionChanged: true }), 'connection');
});
