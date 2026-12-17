import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import path from 'node:path';

const REPOSITORY = path.resolve(import.meta.dirname, '../../../../..');
const FIXTURE = path.join(REPOSITORY, 'libs/replay-format/src/test/resources/gg/modl/minecraft/replay/format/viewer-refusals.txt');
const VERSION_FIVE_READERS = ['readReplay.ts', 'readReplayV5.ts', 'WorldLayout.ts'];
const REFUSAL = /new ReplayFormatError\((['`])(.*?)\1\)/gu;
const INTERPOLATION = /\$\{[^}]*\}/gu;

function viewerRefusals(): string[] {
  const refusals = new Set<string>();
  for (const reader of VERSION_FIVE_READERS) {
    for (const match of readFileSync(path.join(import.meta.dirname, reader), 'utf8').matchAll(REFUSAL)) {
      const message = match[2];
      assert.ok(message !== undefined, reader);
      refusals.add(message.replaceAll(INTERPOLATION, '{}'));
    }
  }
  return [...refusals].sort();
}

function scannedRefusals(): string[] {
  return readFileSync(FIXTURE, 'utf8').split('\n').filter((line) => line !== '').sort();
}

void test('every refusal of the version 5 viewer has a counterpart in the upload scan', () => {
  assert.deepEqual(viewerRefusals(), scannedRefusals());
});
