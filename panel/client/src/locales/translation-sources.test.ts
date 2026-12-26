import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readLines, readLocale, REFERENCE_LOCALE } from '../../../test-support/locale-files.ts';

const DIGEST_LENGTH = 16;

function sourceLine(key: string, text: string): string {
  return `${key} ${createHash('sha256').update(text).digest('hex').slice(0, DIGEST_LENGTH)}`;
}

function without(lines: readonly string[], others: readonly string[]): string {
  const known = new Set(others);
  return lines.filter((line) => !known.has(line)).join('\n');
}

await test('every translation was checked against the current English text', () => {
  const recorded = readLines(new URL('./translation-sources.txt', import.meta.url));
  const current = Array.from(readLocale(REFERENCE_LOCALE), ([key, text]) => sourceLine(key, text)).sort();

  assert.deepEqual(recorded, current,
    `Check these texts in all ten translations, then update translation-sources.txt, which is sorted.\nAdd:\n${without(current, recorded)}\nRemove:\n${without(recorded, current)}`);
});
