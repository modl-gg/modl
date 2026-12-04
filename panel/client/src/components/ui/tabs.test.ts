import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';

const CLIENT = path.resolve(import.meta.dirname, '..', '..');
const TAB_TRIGGER = /<TabsTrigger\b/;
const TAB_PANEL = /<TabsContent\b/;

function components(directory: string): string[] {
  const found: string[] = [];
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    const full = path.join(directory, entry.name);
    if (entry.isDirectory()) found.push(...components(full));
    else if (entry.name.endsWith('.tsx')) found.push(full);
  }
  return found;
}

void test('every tab list renders its tab panels, so each tab controls an existing panel', () => {
  const offending = components(CLIENT)
    .filter((file) => {
      const source = readFileSync(file, 'utf8');
      return TAB_TRIGGER.test(source) && !TAB_PANEL.test(source);
    })
    .map((file) => path.relative(CLIENT, file));
  assert.deepEqual(offending, []);
});
