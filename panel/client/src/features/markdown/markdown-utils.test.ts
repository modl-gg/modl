import test from 'node:test';
import assert from 'node:assert/strict';

import { stripMarkdown } from './markdown-utils.ts';

await test('images and links keep only their text', () => {
  assert.equal(stripMarkdown('![clip](https://x/y.png)'), 'clip');
  assert.equal(stripMarkdown('[site](https://x)'), 'site');
  assert.equal(stripMarkdown('Hacker_One teleported, see ![clip](https://x/a_b_c.mp4)'), 'Hacker_One teleported, see clip');
});

await test('underscores inside player names are kept', () => {
  assert.equal(stripMarkdown('Steve_123 and Alex_9'), 'Steve_123 and Alex_9');
  assert.equal(stripMarkdown('a__b__c'), 'a__b__c');
});

await test('emphasis markers around words are removed', () => {
  assert.equal(stripMarkdown('_italic_ word'), 'italic word');
  assert.equal(stripMarkdown('__bold__'), 'bold');
  assert.equal(stripMarkdown('**b** and *i*'), 'b and i');
});
