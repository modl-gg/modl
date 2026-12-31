import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import i18next from 'i18next';

import {
  APP_PAGES,
  branchOf,
  needsSecondFactorGate,
  needsSignedInProfile,
  pageOf,
  pagePlaceOf,
  pageTitleKey,
  reachableWithoutSettings,
} from './app-pages.ts';
import { z } from '@/lib/zod.ts';

const englishLocale = z.record(z.string(), z.unknown()).parse(
  JSON.parse(readFileSync(new URL('../../locales/en.json', import.meta.url), 'utf8'))
);

const i18n = i18next.createInstance();
await i18n.init({ lng: 'en', resources: { en: { translation: englishLocale } } });

await test('the title of every page is in the reference locale', () => {
  const missing = Object.values(APP_PAGES).map((page) => page.titleKey).filter((key) => !i18n.exists(key));
  assert.deepEqual(missing, []);
});

await test('pages outside the pageTitles group have their own title', () => {
  assert.equal(pageTitleKey('/verify/x'), 'pages.verify.title');
  assert.equal(pageTitleKey('/voice/x'), 'voiceClip.title');
  assert.equal(pageTitleKey('/privacy/moderation'), 'privacy.title');
  assert.equal(pageTitleKey('/panel/unknown'), null);
  assert.equal(pageTitleKey('/missing'), null);
});

await test('a page is found by its segments, with optional last ones and a trailing slash', () => {
  assert.equal(pageOf('/panel/settings'), APP_PAGES['/panel/settings/:page?/:item?']);
  assert.equal(pageOf('/panel/settings/general'), APP_PAGES['/panel/settings/:page?/:item?']);
  assert.equal(pageOf('/panel/settings/punishment-types/6'), APP_PAGES['/panel/settings/:page?/:item?']);
  assert.equal(pageOf('/panel/settings/punishment-types/6/more'), null);
  assert.equal(pageOf('/panel/tickets/'), APP_PAGES['/panel/tickets']);
  assert.equal(pageOf('/panel/tickets/abc'), APP_PAGES['/panel/tickets/:id']);
  assert.equal(pageOf('/ticket'), null);
  assert.equal(pageOf('/'), APP_PAGES['/']);
  assert.equal(pageOf('/PANEL'), null);
});

await test('unknown panel paths stay in the panel, and other unknown paths are public', () => {
  assert.equal(branchOf('/panel/unknown'), 'panel');
  assert.equal(branchOf('/missing'), 'public');
  assert.equal(branchOf('/panel/auth'), 'standalone');
  assert.equal(branchOf('/replay'), 'standalone');
  assert.equal(branchOf('/replay/token'), 'shared-replay');
});

await test('the second factor gate covers the panel, the setup, and staff verification, but no sign-in page', () => {
  for (const location of ['/panel', '/panel/unknown', '/setup', '/setup/ai', '/verify/x']) {
    assert.equal(needsSecondFactorGate(location), true, location);
    assert.equal(needsSignedInProfile(location), true, location);
  }
  for (const location of ['/panel/auth', '/auth', '/auth/link']) {
    assert.equal(needsSecondFactorGate(location), false, location);
    assert.equal(needsSignedInProfile(location), true, location);
  }
  assert.equal(needsSecondFactorGate('/ticket/x'), false);
  assert.equal(needsSignedInProfile('/ticket/x'), false);
});

await test('only pages that work without the public settings open while the settings cannot be loaded', () => {
  const reachable = Object.keys(APP_PAGES).filter((path) => reachableWithoutSettings(path));
  assert.deepEqual(reachable, [
    '/auth/link',
    '/setup/:step?',
    '/verify/:token',
    '/replay',
    '/voice/:token',
    '/reset-password',
    '/replay/:token',
  ]);
});

await test('the place of a page follows from its path', () => {
  assert.deepEqual(pagePlaceOf('/'), { area: 'public', level: 'home', listPage: null });
  assert.deepEqual(pagePlaceOf('/submit-ticket/staff'), { area: 'public', level: 'page', listPage: null });
  assert.deepEqual(pagePlaceOf('/article/rules'), { area: 'public', level: 'record', listPage: '/knowledgebase' });
  assert.deepEqual(pagePlaceOf('/panel/settings/roles/3'), { area: 'panel', level: 'page', listPage: null });
  assert.deepEqual(pagePlaceOf('/panel/tickets/a'), { area: 'panel', level: 'record', listPage: '/panel/tickets' });
  for (const location of ['/setup/ai', '/panel/auth', '/auth/link', '/missing']) assert.equal(pagePlaceOf(location), null, location);
});

await test('every record of the panel and the knowledgebase names a real list page', () => {
  const records = Object.entries(APP_PAGES).filter(([path, page]) => /:[^/?]+(\/|$)/.test(path) && (page.branch === 'panel' || page.branch === 'public'));
  assert.ok(records.length > 0);
  for (const [path, page] of records) assert.ok('listPage' in page && page.listPage in APP_PAGES, path);
});
