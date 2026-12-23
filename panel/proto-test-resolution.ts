import { registerHooks } from 'node:module';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const PROTO_ALIAS = '@proto/';
const generatedRoot = pathToFileURL(path.resolve(import.meta.dirname, '../proto/gen/ts') + path.sep).href;

function generatedSpecifier(specifier: string, parentUrl: string | undefined): string {
  if (specifier.startsWith(PROTO_ALIAS)) {
    return new URL(specifier.slice(PROTO_ALIAS.length), generatedRoot).href;
  }
  const insideGenerated = parentUrl?.startsWith(generatedRoot) ?? false;
  if (insideGenerated && specifier.startsWith('.') && path.extname(specifier) === '') {
    return `${specifier}.ts`;
  }
  return specifier;
}

registerHooks({
  resolve: (specifier, context, nextResolve) => nextResolve(generatedSpecifier(specifier, context.parentURL), context),
});
