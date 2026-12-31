import test from 'node:test';
import assert from 'node:assert/strict';
import { decodePlainText } from './plain-text.ts';

await test('text is decoded and markup stays text', () => {
  assert.equal(decodePlainText(new TextEncoder().encode('<script>alert(1)</script> é')), '<script>alert(1)</script> é');
});

await test('a character cut off by the size limit is dropped', () => {
  assert.equal(decodePlainText(new TextEncoder().encode('ok é').subarray(0, 4)), 'ok ');
});

await test('UTF-16 with a byte order mark is read, other binary data is refused', () => {
  assert.equal(decodePlainText(Uint8Array.of(0xff, 0xfe, 0x68, 0, 0x69, 0)), 'hi');
  assert.equal(decodePlainText(Uint8Array.of(0x50, 0x4b, 3, 4, 0, 0)), null);
});
