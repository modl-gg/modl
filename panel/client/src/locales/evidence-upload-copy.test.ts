import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { extname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { z } from '../lib/zod.ts';

const LOCALES_DIRECTORY = fileURLToPath(new URL('.', import.meta.url));
const LIMIT_KEYS = ['maxFileSize', 'filesTooLarge'] as const;
const evidenceSchema = z.object({ evidence: z.record(z.string(), z.unknown()) });

function evidenceStrings(file: string): Record<string, unknown> {
  return evidenceSchema.parse(JSON.parse(readFileSync(join(LOCALES_DIRECTORY, file), 'utf8'))).evidence;
}

const localeFiles = readdirSync(LOCALES_DIRECTORY).filter((file) => extname(file) === '.json').sort();

await test('every locale names the evidence upload limit from the token instead of a fixed size', () => {
  assert.ok(localeFiles.length > 0);
  for (const file of localeFiles) {
    const evidence = evidenceStrings(file);
    for (const key of LIMIT_KEYS) {
      const value = evidence[key];
      const text = typeof value === 'string' ? value : '';
      assert.match(text, /\{\{limit\}\}/, `${file} evidence.${key} takes the limit`);
      assert.doesNotMatch(text.replaceAll(/\{\{\w+\}\}/g, ''), /\d/, `${file} evidence.${key} has no fixed size`);
    }
  }
});
