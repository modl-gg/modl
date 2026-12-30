import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { contrastRatio, luminanceOfHex, tripletToHex } from './public-theme.ts';

const CLIENT = path.resolve(import.meta.dirname, '../..');
const SOURCE = /\.(ts|tsx)$/;
const STYLESHEET = readFileSync(path.join(CLIENT, 'index.css'), 'utf8');
const TOKEN = /--([a-z0-9-]+):\s*([^;]+);/g;
const TEXT_MINIMUM = 4.5;
const DESTRUCTIVE_FILL_AS_TEXT = /(?<![\w-])text-destructive(?![\w-])/;

type Scheme = 'light' | 'dark';
type Tokens = ReadonlyMap<string, string>;

const SURFACES = ['background', 'card', 'popover', 'muted', 'secondary', 'sidebar-background'] as const;
const TEXT_TOKENS = ['foreground', 'muted-foreground', 'primary', 'destructive-text', 'success', 'warning', 'info'] as const;
const FIELD_SURFACES = ['background', 'card', 'popover', 'sidebar-background'] as const;
const FIELD_TEXT = {
  'field': ['foreground', 'muted-foreground', 'destructive-text', 'success', 'warning', 'info'],
  'field-hover': ['foreground', 'muted-foreground'],
} as const;
const TRANSLUCENT = /^(.+?) \/ ([\d.]+)$/;
const FILLS = ['primary', 'secondary', 'destructive', 'success', 'warning', 'card', 'popover', 'sidebar-primary'] as const;

function block(selector: string): string {
  const start = STYLESHEET.indexOf(selector);
  assert.notEqual(start, -1, selector);
  return STYLESHEET.slice(start, STYLESHEET.indexOf('}', start));
}

function declarations(source: string): Map<string, string> {
  return new Map([...source.matchAll(TOKEN)].map(([, name = '', value = '']) => [name, value.trim()]));
}

function tokens(scheme: Scheme): Tokens {
  const light = declarations(block(':root,'));
  return scheme === 'light' ? light : new Map([...light, ...declarations(block('.dark {'))]);
}

function luminance(scheme: Scheme, name: string): number {
  const value = tokens(scheme).get(name);
  assert.ok(value !== undefined, `${scheme} --${name}`);
  return luminanceOfHex(tripletToHex(value));
}

function contrast(scheme: Scheme, text: string, fill: string): number {
  return contrastRatio(luminance(scheme, text), luminance(scheme, fill));
}

function channels(hex: string): number[] {
  return [1, 3, 5].map((start) => Number.parseInt(hex.slice(start, start + 2), 16));
}

function fieldLuminance(scheme: Scheme, fill: string, surface: string): number {
  const [, color, alpha] = TRANSLUCENT.exec(tokens(scheme).get(fill) ?? '') ?? [];
  const behind = tokens(scheme).get(surface);
  assert.ok(color !== undefined && alpha !== undefined && behind !== undefined, `${scheme} --${fill} on --${surface}`);
  const below = channels(tripletToHex(behind));
  const mixed = channels(tripletToHex(color)).map((channel, index) => Math.round(channel * Number(alpha) + (below[index] ?? 0) * (1 - Number(alpha))));
  return luminanceOfHex(`#${mixed.map((channel) => channel.toString(16).padStart(2, '0')).join('')}`);
}

function failures(scheme: Scheme, pairs: readonly (readonly [string, string])[]): string[] {
  return pairs
    .map(([text, fill]) => ({ text, fill, ratio: contrast(scheme, text, fill) }))
    .filter(({ ratio }) => ratio < TEXT_MINIMUM)
    .map(({ text, fill, ratio }) => `${scheme}: --${text} on --${fill} is ${ratio.toFixed(2)}:1`);
}

function sources(directory: string): string[] {
  const found: string[] = [];
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    const full = path.join(directory, entry.name);
    if (entry.isDirectory()) found.push(...sources(full));
    else if (SOURCE.test(entry.name) && !entry.name.endsWith('.test.ts')) found.push(full);
  }
  return found;
}

for (const scheme of ['light', 'dark'] as const) {
  await test(`every ${scheme} text color is readable on every ${scheme} surface`, () => {
    const pairs = TEXT_TOKENS.flatMap((text) => SURFACES.map((surface) => [text, surface] as const));
    assert.deepEqual(failures(scheme, pairs), []);
  });

  await test(`${scheme} text is readable in fields, buttons, and notices on every surface they sit on`, () => {
    const unreadable = Object.entries(FIELD_TEXT).flatMap(([fill, texts]) => FIELD_SURFACES.flatMap((surface) => texts.flatMap((text) => {
      const ratio = contrastRatio(luminance(scheme, text), fieldLuminance(scheme, fill, surface));
      return ratio < TEXT_MINIMUM ? [`--${text} on --${fill} over --${surface} is ${ratio.toFixed(2)}:1`] : [];
    })));
    assert.deepEqual(unreadable, []);
  });

  await test(`every ${scheme} fill is readable with its own foreground`, () => {
    assert.deepEqual(failures(scheme, FILLS.map((fill) => [`${fill}-foreground`, fill] as const)), []);
  });
}

await test('destructive text uses the text color, because the destructive fill is too dark to read in dark mode', () => {
  const offending = sources(CLIENT)
    .filter((file) => DESTRUCTIVE_FILL_AS_TEXT.test(readFileSync(file, 'utf8')))
    .map((file) => path.relative(CLIENT, file));
  assert.deepEqual(offending, []);
});
