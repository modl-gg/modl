import test from 'node:test';
import assert from 'node:assert/strict';

import { openerOf, returnFocus, type FocusTarget } from './focus-return.ts';

interface FakeElement extends FocusTarget {
  readonly name: string;
  focusCount: () => number;
}

function element(name: string, isConnected = true): FakeElement {
  let focused = 0;
  return {
    name,
    isConnected,
    focus: () => { focused += 1; },
    focusCount: () => focused,
  };
}

const NEVER_LEAVING = () => false;

await test('the focused control is the opener and the page body is none', () => {
  const body = element('body');
  const button = element('delete');
  assert.equal(openerOf({ active: button, body }), button);
  assert.equal(openerOf({ active: body, body }), null);
  assert.equal(openerOf({ active: null, body }), null);
});

await test('focus returns to the opener when it fell to the page body', () => {
  const body = element('body');
  const opener = element('edit role');
  assert.equal(returnFocus(opener, { active: body, body }, NEVER_LEAVING), true);
  assert.equal(opener.focusCount(), 1);
});

await test('focus returns to the opener when nothing holds focus', () => {
  const body = element('body');
  const opener = element('row');
  assert.equal(returnFocus(opener, { active: null, body }, NEVER_LEAVING), true);
  assert.equal(opener.focusCount(), 1);
});

await test('focus returns to the opener from inside the closing window', () => {
  const body = element('body');
  const opener = element('row');
  const close = element('close');
  assert.equal(returnFocus(opener, { active: close, body }, (candidate) => candidate === close), true);
  assert.equal(opener.focusCount(), 1);
});

await test('focus the user already moved elsewhere stays there', () => {
  const body = element('body');
  const opener = element('row');
  const search = element('search');
  assert.equal(returnFocus(opener, { active: search, body }, NEVER_LEAVING), false);
  assert.equal(opener.focusCount(), 0);
});

await test('an opener that left the page and a missing opener take no focus', () => {
  const body = element('body');
  const removed = element('menu item', false);
  assert.equal(returnFocus(removed, { active: body, body }, NEVER_LEAVING), false);
  assert.equal(removed.focusCount(), 0);
  assert.equal(returnFocus(null, { active: body, body }, NEVER_LEAVING), false);
});
