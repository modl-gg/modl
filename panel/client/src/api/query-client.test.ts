import test, { mock } from 'node:test';
import assert from 'node:assert/strict';
import { QueryObserver } from '@tanstack/react-query';

import { ApiHttpError } from './http-error.ts';
import { GATES_ITS_OBSERVERS } from './query-retry.ts';
import { queryClient } from './query-client.ts';

async function requestsOfTwoViews(queryKey: readonly string[], options: { readonly retryOnMount?: false }): Promise<number> {
  const failingRequest = mock.fn(async (): Promise<string> => Promise.reject(new ApiHttpError(500, 'Server Error', '')));
  const query = { ...options, queryKey, retry: false, queryFn: failingRequest };
  for (let view = 0; view < 2; view += 1) {
    const observer = new QueryObserver(queryClient, query);
    const settled = new Promise<void>((resolve) => {
      observer.subscribe(({ fetchStatus }) => { if (fetchStatus === 'idle') resolve(); });
      if (observer.getCurrentResult().fetchStatus === 'idle') resolve();
    });
    await settled;
    observer.destroy();
  }
  queryClient.removeQueries({ queryKey });
  return failingRequest.mock.callCount();
}

await test('a view that opens after a failure asks the server again', async () => {
  assert.equal(await requestsOfTwoViews(['failing-view'], {}), 2);
});

await test('a query whose loading state unmounts its own views does not ask again on its own', async () => {
  assert.equal(await requestsOfTwoViews(['failing-gate'], GATES_ITS_OBSERVERS), 1);
});

await test('finished mutations are not kept in the mutation cache', () => {
  assert.equal(queryClient.getDefaultOptions().mutations?.gcTime, 0);
});
