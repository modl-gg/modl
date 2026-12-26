import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, statSync } from 'node:fs';
import path from 'node:path';

const SOURCE_ROOT = path.resolve(import.meta.dirname, '../..');
const PROTO_ROOT = path.resolve(SOURCE_ROOT, '../../../proto/gen/ts');
const ENTRY = path.join(SOURCE_ROOT, 'main.tsx');
const STATIC_IMPORT = /^(?:import|export)\s+(?!type\s)(?:[^'";]*?\sfrom\s+)?['"]([^'"]+)['"]/gm;
const EXTENSIONS = ['', '.ts', '.tsx'];

const STAFF_MODULES = [
  'components/layout/PanelShell.tsx',
  'components/layout/Sidebar.tsx',
  'contexts/PlayerWindowContext.tsx',
  'components/voice/VoiceDialogHost.tsx',
  'components/replays/ReplayDialogHost.tsx',
  'hooks/use-realtime.tsx',
].map((module) => path.join(SOURCE_ROOT, module));

const STAFF_MESSAGES = ['voice_pb', 'ai_pb', 'transcription_pb', 'live_moderation_pb', 'staff_panel_pb', 'realtime_pb']
  .map((message) => path.join(PROTO_ROOT, 'modl/v1', `${message}.ts`));

function isFile(file: string): boolean {
  return statSync(file, { throwIfNoEntry: false })?.isFile() === true;
}

function basePathOf(specifier: string, importer: string): string | null {
  if (specifier.startsWith('@/')) return path.join(SOURCE_ROOT, specifier.slice(2));
  if (specifier.startsWith('@proto/')) return path.join(PROTO_ROOT, specifier.slice('@proto/'.length));
  if (specifier.startsWith('.')) return path.resolve(path.dirname(importer), specifier);
  return null;
}

function importedSources(importer: string): string[] {
  return [...readFileSync(importer, 'utf8').matchAll(STATIC_IMPORT)].flatMap(([, specifier = '']) => {
    const base = basePathOf(specifier, importer);
    if (base === null) return [];
    const file = EXTENSIONS.map((extension) => `${base}${extension}`).find(isFile);
    assert.ok(file !== undefined, `${specifier} of ${importer} was not found`);
    return /\.tsx?$/.test(file) ? [file] : [];
  });
}

function entryImports(): ReadonlyMap<string, string | null> {
  const importers = new Map<string, string | null>([[ENTRY, null]]);
  for (const importer of importers.keys()) {
    for (const file of importedSources(importer)) {
      if (!importers.has(file)) importers.set(file, importer);
    }
  }
  return importers;
}

function importChain(importers: ReadonlyMap<string, string | null>, file: string): string {
  const chain: string[] = [];
  for (let current: string | null = file; current !== null; current = importers.get(current) ?? null) {
    chain.unshift(path.relative(SOURCE_ROOT, current));
  }
  return chain.join(' > ');
}

await test('the public entry loads neither the staff shell nor the messages of staff features', () => {
  const importers = entryImports();
  assert.ok(importers.has(path.join(SOURCE_ROOT, 'App.tsx')));
  assert.ok(importers.has(path.join(PROTO_ROOT, 'modl/v1/settings_pb.ts')));

  for (const file of [...STAFF_MODULES, ...STAFF_MESSAGES]) {
    assert.ok(isFile(file), `${file} was not found`);
    assert.ok(!importers.has(file), importChain(importers, file));
  }
});
