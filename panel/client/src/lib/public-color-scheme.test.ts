import test from 'node:test';
import assert from 'node:assert/strict';
import { resolvePublicColorScheme } from './public-theme.ts';

const OWNER_DEFAULT_KEY = 'modl-public-color-scheme-default';
const stored = new Map<string, string>([[OWNER_DEFAULT_KEY, 'dark']]);

Object.defineProperty(globalThis, 'window', {
  configurable: true,
  writable: true,
  value: {
    localStorage: {
      getItem: (key: string) => stored.get(key) ?? null,
      setItem: (key: string, value: string) => { stored.set(key, value); },
    },
    matchMedia: () => ({ matches: false }),
  },
});

const scheme = await import('./public-color-scheme.ts');

await test('a returning visitor keeps the remembered owner default from the first paint until the public settings arrive', () => {
  const firstPaint = scheme.initialColorScheme(true);
  const pendingRender = resolvePublicColorScheme(scheme.visitorColorScheme(), scheme.ownerColorScheme(undefined), scheme.systemColorScheme());

  assert.equal(firstPaint, 'dark');
  assert.equal(pendingRender, firstPaint);
  assert.equal(stored.get(OWNER_DEFAULT_KEY), 'dark');
});

await test('the loaded owner default wins and is remembered for the next visit', () => {
  assert.equal(scheme.ownerColorScheme('light'), 'light');

  scheme.rememberOwnerColorScheme('light');

  assert.equal(stored.get(OWNER_DEFAULT_KEY), 'light');
  assert.equal(scheme.ownerColorScheme(undefined), 'light');
  assert.equal(scheme.initialColorScheme(true), 'light');
});

await test('a visitor choice wins over the owner default', () => {
  scheme.chooseVisitorColorScheme('dark');

  assert.equal(scheme.initialColorScheme(true), 'dark');
  assert.equal(resolvePublicColorScheme(scheme.visitorColorScheme(), scheme.ownerColorScheme('light'), scheme.systemColorScheme()), 'dark');
});
