import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, statSync } from 'node:fs';
import path from 'node:path';

const SOURCE_ROOT = path.resolve(import.meta.dirname, '../..');
const PROTO_ROOT = path.resolve(SOURCE_ROOT, '../../../proto/gen/ts');
const ENTRY = path.join(SOURCE_ROOT, 'main.tsx');
const APP = path.join(SOURCE_ROOT, 'app/App.tsx');
const REPLAY_VIEWER = path.join(SOURCE_ROOT, 'replay-viewer/ui/ReplayViewer.tsx');
const OWNER_PAGE = path.join(SOURCE_ROOT, 'features/setup/SetupPage.tsx');
const STATIC_IMPORT = /^(?:import|export)\s+(?!type\s)(?:[^'";]*?\sfrom\s+)?['"]([^'"]+)['"]/gm;
const LAZY_IMPORT = /import\("(@\/[^"]+)"\)/g;
const EXTENSIONS = ['', '.ts', '.tsx'];

const STAFF_MODULES = [
  'app/shell/PanelShell.tsx',
  'app/shell/Sidebar.tsx',
  'features/player/window/PlayerWindowContext.tsx',
  'features/voice/VoiceDialogHost.tsx',
  'features/replay/ReplayDialogHost.tsx',
  'api/realtime/RealtimeProvider.tsx',
].map((module) => path.join(SOURCE_ROOT, module));

const STAFF_PAGE_MODULES = [
  ...STAFF_MODULES,
  path.join(SOURCE_ROOT, 'replay-viewer/ui/labeling/LabelPanel.tsx'),
  path.join(SOURCE_ROOT, 'features/settings/limits.ts'),
];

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

function importedSources(importer: string, imports: RegExp): string[] {
  return [...readFileSync(importer, 'utf8').matchAll(imports)].flatMap(([, specifier = '']) => {
    const base = basePathOf(specifier, importer);
    if (base === null) return [];
    const file = EXTENSIONS.map((extension) => `${base}${extension}`).find(isFile);
    assert.ok(file !== undefined, `${specifier} of ${importer} was not found`);
    return /\.tsx?$/.test(file) ? [file] : [];
  });
}

function staticImports(entry: string): ReadonlyMap<string, string | null> {
  const importers = new Map<string, string | null>([[entry, null]]);
  for (const importer of importers.keys()) {
    for (const file of importedSources(importer, STATIC_IMPORT)) {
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

function assertNotLoaded(importers: ReadonlyMap<string, string | null>, files: readonly string[]): void {
  for (const file of files) {
    assert.ok(isFile(file), `${file} was not found`);
    assert.ok(!importers.has(file), importChain(importers, file));
  }
}

await test('the public entry loads neither the staff shell nor the messages of staff features', () => {
  const importers = staticImports(ENTRY);
  assert.ok(importers.has(APP));
  assert.ok(importers.has(path.join(PROTO_ROOT, 'modl/v1/settings_pb.ts')));
  assertNotLoaded(importers, [...STAFF_MODULES, ...STAFF_MESSAGES]);
});

await test('no page outside the panel loads the staff shell, the player window, or the staff forms', () => {
  const pages = importedSources(APP, LAZY_IMPORT).filter((file) => !STAFF_MODULES.includes(file));
  assert.ok(pages.includes(path.join(SOURCE_ROOT, 'features/ticket/public/PlayerTicketPage.tsx')));
  assert.ok(pages.includes(path.join(SOURCE_ROOT, 'features/ticket/public/SubmitTicketPage.tsx')));
  assert.ok(pages.includes(path.join(SOURCE_ROOT, 'features/replay/SharedReplayPage.tsx')));
  assert.ok(pages.includes(OWNER_PAGE));

  assertNotLoaded(staticImports(OWNER_PAGE), STAFF_MODULES);
  for (const page of [...pages.filter((file) => file !== OWNER_PAGE), REPLAY_VIEWER]) {
    assertNotLoaded(staticImports(page), STAFF_PAGE_MODULES);
  }
});
