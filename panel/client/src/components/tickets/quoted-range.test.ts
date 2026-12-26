import test from 'node:test';
import assert from 'node:assert/strict';

import { quotedRange } from './quoted-range.ts';

function quotedPart(text: string, quoted: string): string | null {
  const range = quotedRange(text, quoted);
  return range === null ? null : text.slice(range.start, range.end);
}

await test('a quote is found whatever its case', () => {
  assert.deepEqual(quotedRange('you are a NOOB', 'a noob'), { start: 8, end: 14 });
});

await test('a letter that grows in lower case does not shift the range', () => {
  assert.equal(quotedPart('İİİ go away now', 'go away'), 'go away');
});

await test('syntax characters of a quote are plain text', () => {
  assert.equal(quotedPart('what?! (really) a/b [1] {2} $5 ^_^ x|y *.*+ \\o/ - ok', '(REALLY) a/b [1] {2} $5 ^_^ x|y *.*+ \\o/ - ok'), '(really) a/b [1] {2} $5 ^_^ x|y *.*+ \\o/ - ok');
  assert.equal(quotedRange('abc', 'a.c'), null);
});

await test('runs of spaces match any run of spaces', () => {
  assert.equal(quotedPart('get  out   of here', ' get out of '), 'get  out   of');
  assert.equal(quotedPart('get out', 'get   out'), 'get out');
});

await test('a quote that is not in the text has no range', () => {
  assert.equal(quotedRange('hello there', 'goodbye'), null);
});

await test('a blank quote has no range', () => {
  assert.equal(quotedRange('hello there', ''), null);
  assert.equal(quotedRange('hello there', '  '), null);
});
