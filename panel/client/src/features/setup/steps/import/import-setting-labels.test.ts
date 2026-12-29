import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { repositoryFile } from '../../../../../../test-support/repository-files.ts';
import { NAMED_SETTINGS } from './import-setting-labels.ts';

const IMPORTED_SETTINGS = repositoryFile('proto/src/testFixtures/resources/gg/modl/proto/fixtures/hosted-import-settings.txt');

await test('every setting a modl.gg import can name has a panel label', () => {
  const imported = readFileSync(IMPORTED_SETTINGS, 'utf8').split('\n').filter((line) => line !== '');
  assert.deepEqual([...NAMED_SETTINGS].sort(), [...imported].sort());
});
