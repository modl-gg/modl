import test from 'node:test';
import assert from 'node:assert/strict';
import { QueryClient, QueryObserver } from '@tanstack/react-query';

import { PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries.ts';
import { markSignedOut, replaceSession, SIGNED_IN_PROFILE_QUERY_KEY } from './session-cache.ts';

const TICKETS_KEY = ['/v1/panel/tickets'];

function clientOf(user: { readonly id: string } | null): QueryClient {
  const client = new QueryClient();
  client.setQueryData(SIGNED_IN_PROFILE_QUERY_KEY, user);
  client.setQueryData(TICKETS_KEY, ['a ticket of the first user']);
  client.setQueryData(PUBLIC_SETTINGS_QUERY_KEY, { name: 'Example' });
  return client;
}

function isStale(client: QueryClient): boolean | undefined {
  return client.getQueryState(SIGNED_IN_PROFILE_QUERY_KEY)?.isInvalidated;
}

await test('a session of another user drops what the first user had loaded', async () => {
  const client = clientOf({ id: 'first' });
  await replaceSession(client);
  assert.equal(client.getQueryData(TICKETS_KEY), undefined);
  assert.deepEqual(client.getQueryData(PUBLIC_SETTINGS_QUERY_KEY), { name: 'Example' });
  assert.equal(isStale(client), true);
  client.clear();
});

await test('a view that is open loads again for the new session', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  client.setQueryData(SIGNED_IN_PROFILE_QUERY_KEY, { id: 'first' });
  client.setQueryData(TICKETS_KEY, ['a ticket of the first user']);
  const observer = new QueryObserver(client, { queryKey: TICKETS_KEY, queryFn: () => ['a ticket of the second user'] });
  const loaded = new Promise<unknown>((resolve) => {
    observer.subscribe(({ data }) => { if (data?.[0] === 'a ticket of the second user') resolve(data); });
  });
  await replaceSession(client);
  assert.deepEqual(await loaded, ['a ticket of the second user']);
  observer.destroy();
  client.clear();
});

await test('a first sign-in only loads the profile again', async () => {
  const client = clientOf(null);
  await replaceSession(client);
  assert.notEqual(client.getQueryData(TICKETS_KEY), undefined);
  assert.equal(isStale(client), true);
  client.clear();
});

await test('a sign-out keeps only the public queries', () => {
  const client = clientOf({ id: 'first' });
  markSignedOut(client);
  assert.equal(client.getQueryData(SIGNED_IN_PROFILE_QUERY_KEY), null);
  assert.equal(client.getQueryData(TICKETS_KEY), undefined);
  assert.deepEqual(client.getQueryData(PUBLIC_SETTINGS_QUERY_KEY), { name: 'Example' });
  client.clear();
});
