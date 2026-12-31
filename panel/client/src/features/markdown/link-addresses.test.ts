import assert from 'node:assert/strict';
import test from 'node:test';
import { linkAddresses } from './link-addresses.ts';

function linked(text: string, type = 'paragraph') {
  const paragraph = { type, children: [{ type: 'text', value: text }] };
  linkAddresses()({ type: 'root', children: [paragraph] });
  return paragraph.children.map((node) => ('url' in node ? `<${String(node.url)}>` : node.value));
}

await test('a typed web address becomes a link and the text around it stays', () => {
  assert.deepEqual(linked('see https://example.com/a?b=c#d now'), ['see ', '<https://example.com/a?b=c#d>', ' now']);
  assert.deepEqual(linked('http://a.com https://b.com'), ['<http://a.com>', ' ', '<https://b.com>']);
});

await test('punctuation after an address is not part of it', () => {
  assert.deepEqual(linked('go to https://example.com/x.'), ['go to ', '<https://example.com/x>', '.']);
  assert.deepEqual(linked('(https://example.com/x)'), ['(', '<https://example.com/x>', ')']);
  assert.deepEqual(linked('https://example.com/a_(b)'), ['<https://example.com/a_(b)>']);
});

await test('only web addresses become links', () => {
  assert.deepEqual(linked('javascript:alert(1) ftp://example.com example.com https://'), ['javascript:alert(1) ftp://example.com example.com https://']);
});

await test('the text of a written link stays one link', () => {
  assert.deepEqual(linked('https://example.com', 'link'), ['https://example.com']);
});

await test('a reply full of punctuation is read at once', () => {
  const longest = `https://x${'.'.repeat(4_995)}a${')'.repeat(4_995)}`;
  const started = performance.now();
  assert.deepEqual(linked(longest), [longest.slice(0, -4_995), ')'.repeat(4_995)].map((text, index) => (index === 0 && URL.canParse(text) ? `<${text}>` : text)));
  assert.ok(performance.now() - started < 1_000);
});
