import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { repositoryFile } from '../../../../test-support/repository-files.ts';
import { REPLAY_REFUSALS } from './ReplayRefusals.ts';

const FIXTURE = repositoryFile('libs/replay-format/src/test/resources/gg/modl/minecraft/replay/format/viewer-refusals.txt');

void test('every refusal of the viewer has a counterpart in the upload scan', () => {
  const scanned = readFileSync(FIXTURE, 'utf8').split('\n').filter((line) => line !== '').sort();
  assert.deepEqual(Object.values(REPLAY_REFUSALS).sort(), scanned);
});
