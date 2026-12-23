import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { z } from '../lib/zod.ts';

const FIXTURE = fileURLToPath(new URL('../../../../backend/src/test/resources/golden/acknowledgement-texts.txt', import.meta.url));
const ENGLISH = fileURLToPath(new URL('./en.json', import.meta.url));
const tree = z.record(z.string(), z.unknown());

function text(path: string): string {
  let node: unknown = JSON.parse(readFileSync(ENGLISH, 'utf8'));
  for (const part of path.split('.')) {
    node = tree.parse(node)[part];
  }
  return z.string().parse(node);
}

await test('every acknowledged warning matches the text its revision was published with', () => {
  const lines = readFileSync(FIXTURE, 'utf8').split('\n').filter((line) => line.trim() !== '');
  assert.ok(lines.length > 0);
  for (const line of lines) {
    const [kind, revision, key, digest] = line.split(' ');
    if (key === undefined || key === '-') continue;
    assert.equal(createHash('sha256').update(text(key)).digest('hex'), digest,
      `${key} changed: bump the ${String(kind)} revision past ${String(revision)} and replace its line (revision and digest) in acknowledgement-texts.txt`);
  }
});
