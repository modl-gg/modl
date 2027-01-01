import test from 'node:test';
import assert from 'node:assert/strict';
import { QueryClient } from '@tanstack/react-query';
import { loadPages, pagesToLoad, withLaterRecords } from './later-records.ts';

const record = (id: string, from: string) => ({ id, from });

await test('a record that a later page repeats is kept once, from the page that came first', () => {
  const first = [record('active', 'first'), record('a', 'first')];
  const later = [record('b', 'second'), record('active', 'second'), record('c', 'third'), record('b', 'third')];

  assert.deepEqual(withLaterRecords(first, later), [
    record('active', 'first'), record('a', 'first'), record('b', 'second'), record('c', 'third'),
  ]);
});

await test('pages that were loaded before are loaded again until the list ends', async () => {
  const fetched: string[] = [];
  const fetchPage = async (cursor: string) => {
    fetched.push(cursor);
    return Promise.resolve({ records: [record(`r${cursor}`, cursor)], nextCursor: cursor === '3' ? '' : String(Number(cursor) + 1) });
  };

  assert.deepEqual(await loadPages(fetchPage, '1', 2), {
    records: [record('r1', '1'), record('r2', '2')], nextCursor: '3', pages: 2,
  });
  assert.deepEqual((await loadPages(fetchPage, '2', 9)).pages, 2);
  assert.deepEqual(fetched, ['1', '2', '2', '3']);
});

await test('a list that starts anew keeps as many pages as the reader had, and a refresh does too', () => {
  const client = new QueryClient();
  const owner = ['players', 'steve', 'notes'];
  const page = (pages: number) => ({ records: [], nextCursor: 'next', pages });

  assert.equal(pagesToLoad(client, owner, [...owner, 'a'], 'a'), 1);
  client.setQueryData([...owner, 'a'], { pages: [page(1), page(1), page(1)], pageParams: ['a', 'b', 'c'] });
  client.setQueryData(['players', 'alex', 'notes', 'a'], { pages: [page(9)], pageParams: ['a'] });
  assert.equal(pagesToLoad(client, owner, [...owner, 'a'], 'd'), 1);
  assert.equal(pagesToLoad(client, owner, [...owner, 'z'], 'z'), 3);

  client.setQueryData([...owner, 'z'], { pages: [page(3)], pageParams: ['z'] });
  assert.equal(pagesToLoad(client, owner, [...owner, 'z'], 'z'), 3);
});
