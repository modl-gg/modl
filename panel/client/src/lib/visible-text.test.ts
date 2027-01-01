import test from 'node:test';
import assert from 'node:assert/strict';
import { hasVisibleText } from './visible-text.ts';

await test('spaces and invisible characters alone are no text', () => {
  const invisible = [0x20, 0x09, 0x0a, 0x85, 0xa0, 0xad, 0x034f, 0x061c, 0x115f, 0x1160, 0x17b4, 0x180e, 0x200b, 0x200d, 0x202e, 0x2028, 0x2060,
    0x2800, 0x3000, 0x3164, 0xfe0f, 0xfeff, 0xffa0, 0xe0020];
  assert.equal(hasVisibleText(''), false);
  assert.equal(hasVisibleText(null), false);
  assert.equal(hasVisibleText(undefined), false);
  for (const point of invisible) assert.equal(hasVisibleText(String.fromCodePoint(point)), false, point.toString(16));
  assert.equal(hasVisibleText(invisible.map((point) => String.fromCodePoint(point)).join('')), false);
});

await test('one visible character in any language is text', () => {
  for (const text of ['a', ' . ', '\u200b1', 'नमस्ते', '你好', 'привет', 'مرحبا', '👍', '❤️']) assert.equal(hasVisibleText(text), true, text);
});
