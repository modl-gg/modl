import test from 'node:test';
import assert from 'node:assert/strict';

import { DEFAULT_TICKET_LIST_FILTERS, type TicketListFilters } from './ticket-list-filters.ts';
import { parseTicketListSearch, withTicketListFilters } from './ticket-list-search.ts';

const DEFAULTS: Required<TicketListFilters> = DEFAULT_TICKET_LIST_FILTERS;

const EVERY_FILTER: Required<TicketListFilters> = {
  ...DEFAULTS,
  page: 3,
  search: 'fly hack & more, please',
  status: 'closed',
  types: ['player', 'application'],
  labels: ['needs, review', 'R&D', 'two words'],
  assignees: ['none', 'Mod_One'],
  media: ['voice', 'replay'],
  automod: true,
  sort: 'least-recently-updated',
};

await test('every filter survives the address', () => {
  assert.deepEqual(parseTicketListSearch(withTicketListFilters('', EVERY_FILTER)), EVERY_FILTER);
});

await test('an address without parameters shows the defaults', () => {
  assert.deepEqual(parseTicketListSearch(''), DEFAULTS);
});

await test('default values stay out of the address', () => {
  assert.equal(withTicketListFilters('', DEFAULTS), '');
  assert.equal(withTicketListFilters('page=4&q=x&status=closed&type=bug&source=automod&sort=oldest', DEFAULTS), '');
  assert.equal(withTicketListFilters('', { ...DEFAULTS, page: 2 }), 'page=2');
});

await test('unknown values fall back to the defaults', () => {
  for (const page of ['0', '-1', '1.5', 'two', '', '1e3', '9999999999']) {
    assert.equal(parseTicketListSearch(`page=${page}`).page, 1, page);
  }
  assert.deepEqual(
    parseTicketListSearch('status=any&type=gone&type=bug&media=film&media=voice&sort=random&source=staff'),
    { ...DEFAULTS, types: ['bug'], media: ['voice'] },
  );
});

await test('repeated values count once', () => {
  assert.deepEqual(parseTicketListSearch('label=a&label=b&label=a&label=&type=bug&type=bug'), { ...DEFAULTS, types: ['bug'], labels: ['a', 'b'] });
});

await test('longer searches and lists than the server takes are cut', () => {
  const labels = Array.from({ length: 60 }, (_, index) => `label=l${String(index)}`).join('&');
  const parsed = parseTicketListSearch(`q=${'x'.repeat(300)}&${labels}`);
  assert.equal(parsed.search, 'x'.repeat(256));
  assert.equal(parsed.labels.length, 50);
});

await test('parameters of open windows and dialogs are kept', () => {
  const search = 'player=abc&page=2&punishment=p1&replay=r1&voice=v1';
  assert.equal(withTicketListFilters(search, { ...DEFAULTS, labels: ['a'] }), 'player=abc&punishment=p1&replay=r1&voice=v1&label=a');
});
