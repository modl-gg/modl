import test from 'node:test';
import assert from 'node:assert/strict';

import { blockInsertion, mediaMarkdown } from './markdown-media.ts';

const OBJECT_URL = '/v1/storage/objects/modl_instance/article/spawn.png';

await test('an uploaded image becomes an image and any other file a link', () => {
  assert.equal(mediaMarkdown({ name: 'spawn.png', url: OBJECT_URL, contentType: 'image/png' }), `![spawn.png](${OBJECT_URL})`);
  assert.equal(mediaMarkdown({ name: 'rules.txt', url: '/v1/storage/objects/rules.txt', contentType: 'text/plain' }), '[rules.txt](/v1/storage/objects/rules.txt)');
});

await test('file names and addresses cannot break out of the link', () => {
  assert.equal(
    mediaMarkdown({ name: 'map [old] \\ v2.png', url: 'https://cdn.example/a b(1)<x>.png', contentType: 'image/png' }),
    '![map \\[old\\] \\\\ v2.png](https://cdn.example/a%20b%281%29%3Cx%3E.png)',
  );
});

await test('an inserted block stands in its own paragraph', () => {
  assert.equal(blockInsertion('', '', 'B'), 'B');
  assert.equal(blockInsertion('Intro', '', 'B'), '\n\nB');
  assert.equal(blockInsertion('Intro\n', '', 'B'), '\nB');
  assert.equal(blockInsertion('Intro\n\n', '', 'B'), 'B');
  assert.equal(blockInsertion('', 'Outro', 'B'), 'B\n\n');
  assert.equal(blockInsertion('', '\nOutro', 'B'), 'B\n');
  assert.equal(blockInsertion('', '\n\nOutro', 'B'), 'B');
  assert.equal(blockInsertion('Intro', 'Outro', 'B'), '\n\nB\n\n');
});
