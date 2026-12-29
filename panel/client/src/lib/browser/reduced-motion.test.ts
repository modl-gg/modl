import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';

const CLIENT = path.resolve(import.meta.dirname, '../..');
const STYLESHEET = path.join(CLIENT, 'index.css');
const MOTION_OWNER = path.join('lib', 'browser', 'reduced-motion.ts');
const SOURCE = /\.(ts|tsx)$/;
const OWN_MOTION_RULE = /prefers-reduced-motion|motion-reduce:|motion-safe:|behavior:\s*'smooth'/;
const REDUCED_MOTION_MEDIA = '@media (prefers-reduced-motion: reduce)';
const REQUIRED_DECLARATIONS = [
  'animation-duration: 0.01ms !important;',
  'animation-iteration-count: 1 !important;',
  'transition-duration: 0.01ms !important;',
  'scroll-behavior: auto !important;',
];

let reducedMotion = false;
const queries: string[] = [];

Object.defineProperty(globalThis, 'window', {
  configurable: true,
  writable: true,
  value: {
    matchMedia: (query: string) => {
      queries.push(query);
      return { matches: reducedMotion };
    },
  },
});

const motion = await import('./reduced-motion.ts');

function sources(directory: string): string[] {
  const found: string[] = [];
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    const full = path.join(directory, entry.name);
    if (entry.isDirectory()) found.push(...sources(full));
    else if (SOURCE.test(entry.name) && !entry.name.endsWith('.test.ts')) found.push(full);
  }
  return found;
}

function blockAfter(css: string, opener: string): string {
  const start = css.indexOf(opener);
  if (start < 0) return '';
  const open = css.indexOf('{', start);
  let depth = 0;
  for (let index = open; index < css.length; index += 1) {
    if (css[index] === '{') depth += 1;
    if (css[index] === '}') depth -= 1;
    if (depth === 0) return css.slice(open + 1, index);
  }
  return '';
}

await test('reduced motion stills every animation and transition from the base layer, so utility animations cannot win', () => {
  const baseLayer = blockAfter(readFileSync(STYLESHEET, 'utf8'), '@layer base');
  const reducedMotionRule = blockAfter(baseLayer, REDUCED_MOTION_MEDIA);

  assert.notEqual(reducedMotionRule, '');
  for (const declaration of REQUIRED_DECLARATIONS) assert.ok(reducedMotionRule.includes(declaration), declaration);
  assert.equal(readFileSync(STYLESHEET, 'utf8').split(REDUCED_MOTION_MEDIA).length, 2);
});

await test('scripted motion asks the one reduced motion owner instead of its own media query or smooth scroll', () => {
  const offending = sources(CLIENT)
    .filter((file) => path.relative(CLIENT, file) !== MOTION_OWNER)
    .filter((file) => OWN_MOTION_RULE.test(readFileSync(file, 'utf8')))
    .map((file) => path.relative(CLIENT, file));
  assert.deepEqual(offending, []);
});

await test('scrolling jumps instead of gliding while reduced motion is preferred', () => {
  reducedMotion = false;
  assert.equal(motion.prefersReducedMotion(), false);
  assert.equal(motion.motionScrollBehavior(), 'smooth');

  reducedMotion = true;
  assert.equal(motion.prefersReducedMotion(), true);
  assert.equal(motion.motionScrollBehavior(), 'auto');
  assert.ok(queries.every((query) => query === '(prefers-reduced-motion: reduce)'));
});
