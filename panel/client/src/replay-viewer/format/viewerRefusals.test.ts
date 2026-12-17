import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { REPLAY_REFUSALS } from './ReplayRefusals.ts';

const REPOSITORY = path.resolve(import.meta.dirname, '../../../../..');
const FIXTURE = path.join(REPOSITORY, 'libs/replay-format/src/test/resources/gg/modl/minecraft/replay/format/viewer-refusals.txt');

void test('every refusal of the viewer has a counterpart in the upload scan', () => {
  const scanned = readFileSync(FIXTURE, 'utf8').split('\n').filter((line) => line !== '').sort();
  assert.deepEqual(Object.values(REPLAY_REFUSALS).sort(), scanned);
});
