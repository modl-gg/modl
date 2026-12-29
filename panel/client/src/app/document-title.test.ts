import test from 'node:test';
import assert from 'node:assert/strict';

import { documentTitleOf } from './document-title.ts';
import { currentPageName, setPageName, subscribeToPageName } from '@/lib/navigation/page-name.ts';

await test('the name a page gives itself comes before the title of its path', () => {
  assert.equal(documentTitleOf({ pageName: 'How to appeal', pathTitle: 'Knowledge Base', serverName: 'Example' }), 'How to appeal - Example');
  assert.equal(documentTitleOf({ pageName: null, pathTitle: 'Knowledge Base', serverName: 'Example' }), 'Knowledge Base - Example');
});

await test('a missing part leaves no separator', () => {
  assert.equal(documentTitleOf({ pageName: null, pathTitle: null, serverName: 'Example' }), 'Example');
  assert.equal(documentTitleOf({ pageName: null, pathTitle: 'Tickets', serverName: '' }), 'Tickets');
  assert.equal(documentTitleOf({ pageName: null, pathTitle: null, serverName: '' }), '');
});

await test('the page name tells its listeners only about changes', () => {
  let changes = 0;
  const unsubscribe = subscribeToPageName(() => { changes += 1; });
  setPageName('How to appeal');
  setPageName('How to appeal');
  assert.equal(currentPageName(), 'How to appeal');
  assert.equal(changes, 1);
  setPageName(null);
  assert.equal(currentPageName(), null);
  assert.equal(changes, 2);
  unsubscribe();
  setPageName('Rules');
  assert.equal(changes, 2);
  setPageName(null);
});
