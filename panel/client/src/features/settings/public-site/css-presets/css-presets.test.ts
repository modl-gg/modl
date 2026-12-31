import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const HOOK = /\[(data-modl(?:-page|-sender)?)="([^"]+)"\]/g;
const REMOTE = /url\((?!["']?data:)/i;

const folder = fileURLToPath(new URL('.', import.meta.url));
const files = readdirSync(folder);
const presets = files.filter((file) => file.endsWith('.css'));
const publishedHooks = new Set(readFileSync(new URL('../../../public-theme/public-style-hooks.golden.txt', import.meta.url), 'utf8').trim().split('\n'));

function cssOf(file: string): string {
  return readFileSync(new URL(file, import.meta.url), 'utf8');
}

await test('every preset is offered and has a picture', () => {
  const offered = readFileSync(new URL('css-presets.ts', import.meta.url), 'utf8');
  assert.ok(presets.length > 0);
  for (const file of presets) {
    assert.ok(offered.includes(`'./${file}?raw'`), file);
    assert.ok(files.includes(file.replace('.css', '.webp')), file);
  }
});

await test('presets use only published styling hooks', () => {
  for (const file of presets) {
    const unknown = [...cssOf(file).matchAll(HOOK)].map((match) => `${match[1] ?? ''}=${match[2] ?? ''}`).filter((hook) => !publishedHooks.has(hook));
    assert.deepEqual(unknown, [], file);
  }
});

await test('presets load nothing from another server', () => {
  for (const file of presets) {
    assert.doesNotMatch(cssOf(file), REMOTE, file);
  }
});
