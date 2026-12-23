import { registerHooks } from 'node:module';
import { extname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const PANEL_SOURCES = join(import.meta.dirname, '..', 'client', 'src');
const PROTO_SOURCES = join(import.meta.dirname, '..', '..', 'proto', 'gen', 'ts');
const ALIASES: ReadonlyMap<string, string> = new Map([
  ['@/', PANEL_SOURCES],
  ['@proto/', PROTO_SOURCES],
]);
const SOURCE_ROOTS = [PANEL_SOURCES, PROTO_SOURCES];

function isRelative(specifier: string): boolean {
  return specifier.startsWith('./') || specifier.startsWith('../');
}

function inSources(parentURL: string | undefined): parentURL is string {
  if (parentURL?.startsWith('file:') !== true) return false;
  const parent = fileURLToPath(parentURL);
  return SOURCE_ROOTS.some((root) => parent.startsWith(root));
}

function sourcePath(specifier: string, parentURL: string | undefined): string | null {
  for (const [prefix, root] of ALIASES) {
    if (specifier.startsWith(prefix)) return join(root, specifier.slice(prefix.length));
  }
  if (isRelative(specifier) && inSources(parentURL)) return fileURLToPath(new URL(specifier, parentURL));
  return null;
}

registerHooks({
  resolve(specifier, context, nextResolve) {
    const path = sourcePath(specifier, context.parentURL);
    if (path === null) return nextResolve(specifier, context);
    return nextResolve(pathToFileURL(extname(path) === '' ? `${path}.ts` : path).href, context);
  },
});
