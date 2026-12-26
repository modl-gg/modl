import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

import { repositoryFile } from '../../../test-support/repository-files.ts';

const PANEL = path.resolve(import.meta.dirname, '../../..');
const TEST_SUPPORT = path.join(PANEL, 'test-support');
const GENERATED_PROTO = path.resolve(PANEL, '../proto/gen/ts');
const READERS_OF_OUTSIDE_FILES: ReadonlySet<string> = new Set(['repository-files.ts', 'module-resolution.ts']);
const PARENT_PATH_LITERAL = /(['"`])(\.\.\/[^'"`$]*)/g;

function isInside(folder: string, file: string): boolean {
  const relative = path.relative(folder, file);
  return relative === '' || (!relative.startsWith('..') && !path.isAbsolute(relative));
}

function filesIn(directory: string, accepts: (name: string) => boolean): string[] {
  return readdirSync(directory, { recursive: true, withFileTypes: true })
    .filter((entry) => entry.isFile() && accepts(entry.name))
    .map((entry) => path.join(entry.parentPath, entry.name));
}

function outsidePaths(file: string): string[] {
  return Array.from(readFileSync(file, 'utf8').matchAll(PARENT_PATH_LITERAL), (match) => match[2] ?? '')
    .filter((literal) => {
      const target = path.resolve(path.dirname(file), literal);
      return !isInside(PANEL, target) && !isInside(GENERATED_PROTO, target);
    });
}

await test('a listed file and a file below a listed folder are readable', () => {
  const listed = repositoryFile('backend/src/test/resources/golden/produces-mutes.txt');
  assert.ok(existsSync(listed));
  assert.equal(path.relative(PANEL, fileURLToPath(listed)).split(path.sep)[0], '..');
  assert.ok(existsSync(repositoryFile('wiki/Home.md')));
});

await test('an unlisted path, a sibling of a listed file, and a path that climbs are refused', () => {
  for (const refused of [
    'backend/build.gradle.kts',
    'backend/src/test/resources/golden/member-endpoints.txt',
    'backend/src/test/resources/golden/produces-mutes.txt.bak',
    'wiki/../backend/build.gradle.kts',
  ]) {
    assert.throws(() => repositoryFile(refused), { message: `${refused} is not listed in panel/test-support/repository-files.txt` });
  }
});

await test('the list is sorted, has no repeats, and names only files and folders that exist', () => {
  const listed = readFileSync(path.join(TEST_SUPPORT, 'repository-files.txt'), 'utf8').trimEnd().split('\n');
  assert.deepEqual(listed, [...new Set(listed)].sort());
  assert.deepEqual(listed.filter((entry) => !existsSync(repositoryFile(entry))), []);
});

await test('panel tests reach files outside the panel only through the list', () => {
  const tests = filesIn(path.join(PANEL, 'client', 'src'), (name) => name.endsWith('.test.ts'));
  const support = filesIn(TEST_SUPPORT, (name) => name.endsWith('.ts') && !READERS_OF_OUTSIDE_FILES.has(name));
  assert.ok(tests.length > 0);
  const offenders = [...tests, ...support].flatMap((file) =>
    outsidePaths(file).map((literal) => `${path.relative(PANEL, file)}: ${literal}`));
  assert.deepEqual(offenders, []);
});
