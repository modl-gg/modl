import test from 'node:test';
import assert from 'node:assert/strict';

import { homePath, homepageRedirect, publicPreview } from './home-path.ts';

await test('home is the public homepage while it is shown and the panel once it is off', () => {
  assert.equal(homePath(true), '/');
  assert.equal(homePath(false), '/panel');
});

await test('only the root moves to the panel while the homepage is off', () => {
  assert.equal(homepageRedirect('/', false), '/panel');
  assert.equal(homepageRedirect('/', true), null);
  for (const location of ['/knowledgebase', '/article/rules', '/appeal', '/ticket/abc', '/replay/token', '/panel', '/panel/auth']) {
    assert.equal(homepageRedirect(location, false), null, location);
  }
});

await test('the public preview opens the homepage while it is shown and the knowledgebase once it is off', () => {
  assert.deepEqual(publicPreview(true), { page: 'homepage', path: '/' });
  assert.deepEqual(publicPreview(false), { page: 'knowledgebase', path: '/knowledgebase' });
});
