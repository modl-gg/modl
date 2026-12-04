import test from 'node:test';
import assert from 'node:assert/strict';

import { queryClient } from './queryClient.ts';

await test('finished mutations are not kept in the mutation cache', () => {
  assert.equal(queryClient.getDefaultOptions().mutations?.gcTime, 0);
});
