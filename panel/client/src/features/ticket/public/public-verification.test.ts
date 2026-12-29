import test, { mock } from 'node:test';
import assert from 'node:assert/strict';

import { PublicTicketResponseSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { ApiHttpError } from '@/api/http-error';
import { fetchPublicRecord } from './public-verification.ts';

Object.defineProperty(globalThis, 'window', { configurable: true, writable: true, value: {} });

async function fetchWithRefusal(body: string) {
  mock.method(globalThis, 'fetch', async () => Promise.resolve(new Response(body, { status: 403 })));
  try {
    return await fetchPublicRecord('SUPPORT-1', PublicTicketResponseSchema);
  } finally {
    mock.restoreAll();
  }
}

await test('a record that asks for a code opens the verification step', async () => {
  const refusal = JSON.stringify({ status: 403, requiresVerification: true, emailHint: 'p***@example.org', code: 'RECORD_VERIFICATION_REQUIRED' });
  assert.deepEqual(await fetchWithRefusal(refusal), {
    requiresVerification: true,
    emailHint: 'p***@example.org',
    recordId: 'SUPPORT-1',
  });
});

await test('every other refusal is an ordinary error', async () => {
  for (const refusal of [
    JSON.stringify({ status: 403, message: 'Not allowed', code: 'PERMISSION_DENIED' }),
    '<html>blocked by the proxy</html>',
  ]) {
    await assert.rejects(fetchWithRefusal(refusal), (error) => error instanceof ApiHttpError && error.status === 403);
  }
});
