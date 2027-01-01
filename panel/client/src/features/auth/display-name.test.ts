import test from 'node:test';
import assert from 'node:assert/strict';
import { DISPLAY_NAME_MAX_LENGTH, isValidDisplayName, storedDisplayName } from './display-name.ts';

await test('the display name limit is the one the server enforces', () => {
  assert.equal(DISPLAY_NAME_MAX_LENGTH, 64);
});

await test('names can use every alphabet', () => {
  for (const name of ['byteful', 'Lena_02', 'J. R. Smith', 'Anne-Marie', 'Zoë', 'Zoe\u0308', 'Иван', 'محمد', 'שָׁלוֹם', 'प्रिया', '田中 太郎', '김민수', '٣٤', ' Owner ']) {
    assert.equal(isValidDisplayName(name), true, name);
  }
});

await test('empty, oddly spaced, and symbol names are refused', () => {
  for (const name of ['', '   ', 'a  b', 'a\u00a0b', 'a\tb', 'a\nb', 'a/b', '<b>a</b>', '[a]', 'a@b', '👍', '★', '\u0301a']) {
    assert.equal(isValidDisplayName(name), false, name);
  }
});

await test('invisible characters are refused, also those that count as letters', () => {
  for (const point of [0x200b, 0x200d, 0x202e, 0x034f, 0x115f, 0x1160, 0x3164, 0xffa0, 0xfe0f, 0x2800, 0xad]) {
    assert.equal(isValidDisplayName(`a${String.fromCodePoint(point)}b`), false, point.toString(16));
  }
});

await test('links are refused, and initials are not links', () => {
  for (const name of ['example.com', 'www.example.de', 'Join play.example.net', 'пример.рф', '1.example']) assert.equal(isValidDisplayName(name), false, name);
  for (const name of ['J.R.', 'Dr. Who', 'v1.2']) assert.equal(isValidDisplayName(name), true, name);
});

await test('a word cannot mix Latin with Cyrillic or Greek letters', () => {
  for (const name of ['\u0410dmin', 'b\u0443teful', '\u0391dmin', 'The \u0410dmin', 'Mod_\u0410']) assert.equal(isValidDisplayName(name), false, name);
  for (const name of ['Иван Smith', 'Иван_2', 'Νίκος Smith', 'さくらSan', '田中Ken']) assert.equal(isValidDisplayName(name), true, name);
});

await test('the length is counted in characters after trimming', () => {
  assert.equal(isValidDisplayName(`  ${'x'.repeat(DISPLAY_NAME_MAX_LENGTH)}  `), true);
  assert.equal(isValidDisplayName('x'.repeat(DISPLAY_NAME_MAX_LENGTH + 1)), false);
  assert.equal(isValidDisplayName('\u{20000}'.repeat(DISPLAY_NAME_MAX_LENGTH)), true);
});

await test('a name is stored trimmed and composed', () => {
  assert.equal(storedDisplayName(' Zoe\u0308 '), 'Zoë');
});
