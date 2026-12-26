import { readdirSync, readFileSync } from 'node:fs';
import { basename, extname } from 'node:path';
import { z } from '../client/src/lib/zod.ts';

interface LocaleTree { [key: string]: string | LocaleTree }

export type LocaleStrings = ReadonlyMap<string, string>;

export const REFERENCE_LOCALE = 'en';

const LOCALES_DIRECTORY = new URL('../client/src/locales/', import.meta.url);
const localeTreeSchema: z.ZodType<LocaleTree> = z.lazy(() => z.record(z.string(), z.union([z.string(), localeTreeSchema])));

function flatten(tree: LocaleTree, prefix = '', into = new Map<string, string>()): LocaleStrings {
  for (const [segment, value] of Object.entries(tree)) {
    const key = prefix ? `${prefix}.${segment}` : segment;
    if (typeof value === 'string') {
      into.set(key, value);
    } else {
      flatten(value, key, into);
    }
  }
  return into;
}

export function localeCodes(): string[] {
  return readdirSync(LOCALES_DIRECTORY)
    .filter((file) => extname(file) === '.json')
    .map((file) => basename(file, '.json'))
    .sort();
}

export function translatedLocales(): string[] {
  return localeCodes().filter((code) => code !== REFERENCE_LOCALE);
}

export function readLocale(code: string): LocaleStrings {
  return flatten(localeTreeSchema.parse(JSON.parse(readFileSync(new URL(`${code}.json`, LOCALES_DIRECTORY), 'utf8'))));
}

export function readLines(file: URL): string[] {
  return readFileSync(file, 'utf8').split('\n').filter((line) => line !== '');
}
