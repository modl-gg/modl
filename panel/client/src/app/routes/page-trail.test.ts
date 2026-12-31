import test from 'node:test';
import assert from 'node:assert/strict';
import { followTrail, startTrail } from './page-trail.ts';

const PLAYER = '/panel/player/a';
const TICKET = '/panel/tickets/t';

function visit(first: string) {
  let trail = startTrail(first);
  const move = (kind: 'push' | 'replace' | 'history') => (path: string) => {
    trail = followTrail(trail, path, kind);
    return trail.direction;
  };
  return { click: move('push'), redirect: move('replace'), browser: move('history'), length: () => trail.entries.length };
}

await test('a click on a record slides forward from any page, also the second time', () => {
  for (const page of ['/panel', '/panel/tickets', '/panel/audit', '/panel/lookup', '/panel/settings/roles', PLAYER]) {
    const { click, browser } = visit(page);
    assert.deepEqual([click(TICKET), browser(page), click(TICKET)], ['forward', 'back', 'forward'], page);
  }
});

await test('a record seen earlier still slides forward when it is opened again', () => {
  const { click } = visit('/panel/tickets');
  assert.deepEqual([click(TICKET), click('/panel/lookup'), click(PLAYER), click(TICKET)], ['forward', null, 'forward', 'forward']);
  assert.deepEqual([click('/panel'), click(TICKET)], [null, 'forward']);
});

await test('a click back to the list of a record slides back, wherever it was opened', () => {
  for (const [record, list] of [[TICKET, '/panel/tickets'], [PLAYER, '/panel/lookup'], ['/article/rules', '/knowledgebase'], ['/article/rules', '/']] as const) {
    assert.equal(visit(record).click(list), 'back', `${record} to ${list}`);
  }
  const { click } = visit('/panel');
  assert.deepEqual([click(PLAYER), click('/panel/lookup')], ['forward', 'back']);
});

await test('the menu stays still, also when leaving a record that was opened directly', () => {
  const { click, browser } = visit(TICKET);
  assert.deepEqual([click('/panel/audit'), browser(TICKET), browser('/panel/audit')], [null, null, null]);
});

await test('the browser buttons undo and repeat the slide of the click', () => {
  const { click, browser } = visit('/panel');
  assert.deepEqual([click(TICKET), click('/panel/tickets')], ['forward', 'back']);
  assert.deepEqual([browser(TICKET), browser('/panel'), browser(TICKET), browser('/panel/tickets')], ['forward', 'back', 'forward', 'back']);
});

await test('browser steps to a page from before a reload follow the same rule as a click', () => {
  assert.equal(visit(TICKET).browser('/panel/tickets'), 'back');
  assert.equal(visit('/panel/tickets').browser(TICKET), 'forward');
  assert.equal(visit(TICKET).browser('/panel/audit'), null);
});

await test('a redirect takes the place of the page it left', () => {
  const { click, redirect, browser } = visit('/panel');
  assert.deepEqual([click('/panel/tickets'), redirect(TICKET), browser('/panel')], [null, 'forward', 'back']);
});

await test('every public page slides in from the homepage and back to it', () => {
  const { click, browser } = visit('/');
  assert.deepEqual([click('/appeal'), click('/ticket/x'), browser('/appeal'), browser('/')], ['forward', 'forward', 'back', 'back']);
  assert.deepEqual([click('/submit-ticket/staff'), click('/ticket/x'), click('/')], ['forward', 'forward', 'back']);
});

await test('sign-in, setup, unknown pages, and changing between the panel and the public pages stay still', () => {
  const { click } = visit('/');
  for (const path of ['/panel', '/panel/auth', '/setup', '/setup/ai', '/missing', '/']) assert.equal(click(path), null, path);
});

await test('a long visit does not grow the trail without end', () => {
  const { click, browser, length } = visit('/panel');
  for (let i = 0; i < 200; i += 1) click(`/panel/player/${i}`);
  assert.equal(length(), 64);
  assert.equal(browser('/panel/player/198'), 'back');
});
