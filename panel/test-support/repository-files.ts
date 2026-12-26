import { readFileSync } from 'node:fs';

const REPOSITORY = new URL('../../', import.meta.url);

const LISTED_PATHS: readonly string[] = readFileSync(new URL('./repository-files.txt', import.meta.url), 'utf8')
  .split('\n')
  .filter((line) => line !== '');

function isListed(path: string): boolean {
  return LISTED_PATHS.some((listed) => (listed.endsWith('/') ? path.startsWith(listed) : path === listed));
}

export function repositoryFile(path: string): URL {
  if (path.split('/').includes('..') || !isListed(path)) {
    throw new Error(`${path} is not listed in panel/test-support/repository-files.txt`);
  }
  return new URL(path, REPOSITORY);
}
