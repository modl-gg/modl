import test, { mock } from 'node:test';
import assert from 'node:assert/strict';

import {
  publicRecordFetch,
  readPublicRecordAccessKey,
  readPublicRecordToken,
  rememberPublicRecordGrant,
} from './public-record-access.ts';

const HOUR_MS = 60 * 60 * 1000;
const DAY_MS = 24 * HOUR_MS;
const VERIFICATION_REFUSAL = JSON.stringify({ status: 403, requiresVerification: true, code: 'RECORD_VERIFICATION_REQUIRED' });

interface SentRequest {
  readonly path: string;
  readonly token: string | null;
}

function memoryStorage(entries: Map<string, string>) {
  return {
    getItem: (key: string) => entries.get(key) ?? null,
    setItem: (key: string, value: string) => {
      entries.set(key, value);
    },
    removeItem: (key: string) => {
      entries.delete(key);
    },
  };
}

function browserWith(localStorage: unknown): void {
  Object.defineProperty(globalThis, 'window', { configurable: true, writable: true, value: { localStorage } });
}

function emptyBrowser(): Map<string, string> {
  const entries = new Map<string, string>();
  browserWith(memoryStorage(entries));
  return entries;
}

function answerWith(...answers: readonly (() => Response)[]): SentRequest[] {
  const sent: SentRequest[] = [];
  mock.method(globalThis, 'fetch', async (path: string, init: RequestInit) => {
    const answer = answers[sent.length];
    assert.ok(answer, 'no further request was expected');
    sent.push({ path, token: new Headers(init.headers).get('X-Modl-Record-Token') });
    return Promise.resolve(answer());
  });
  return sent;
}

const accepted = () => new Response('{}', { status: 200 });
const refused = (body: string) => () => new Response(body, { status: 403 });

await test('an emailed link does not replace a verification', () => {
  emptyBrowser();
  rememberPublicRecordGrant('side-by-side', 'code-token', 'verification');
  rememberPublicRecordGrant('side-by-side', 'link-key', 'access-key');
  assert.equal(readPublicRecordToken('side-by-side'), 'code-token');
  assert.equal(readPublicRecordAccessKey('side-by-side'), 'link-key');
});

await test('a verification lasts one day and an access key seven', (context) => {
  emptyBrowser();
  context.mock.timers.enable({ apis: ['Date'], now: 1_000 });
  rememberPublicRecordGrant('lifetimes', 'code-token', 'verification');
  rememberPublicRecordGrant('lifetimes', 'link-key', 'access-key');
  context.mock.timers.tick(DAY_MS - 1);
  assert.equal(readPublicRecordToken('lifetimes'), 'code-token');
  context.mock.timers.tick(1);
  assert.equal(readPublicRecordToken('lifetimes'), 'link-key');
  context.mock.timers.tick(6 * DAY_MS);
  assert.equal(readPublicRecordToken('lifetimes'), null);
});

await test('a browser that blocks its storage keeps the grants for this page', () => {
  Object.defineProperty(globalThis, 'window', {
    configurable: true,
    writable: true,
    value: {
      get localStorage(): never {
        throw new Error('blocked');
      },
    },
  });
  rememberPublicRecordGrant('blocked-storage', 'link-key', 'access-key');
  assert.equal(readPublicRecordToken('blocked-storage'), 'link-key');
});

await test('a verification in the former single slot moves to its own', () => {
  const entries = emptyBrowser();
  const issuedAt = Date.now() - HOUR_MS;
  entries.set('modl.recordAccess.former', JSON.stringify({ token: 'code-token', grant: 'verification', expiresAt: issuedAt + 7 * DAY_MS }));
  assert.equal(readPublicRecordAccessKey('former'), null);
  assert.equal(readPublicRecordToken('former'), 'code-token');
  assert.equal(entries.has('modl.recordAccess.former'), false);
  assert.deepEqual(JSON.parse(entries.get('modl.recordVerification.former') ?? 'null'), {
    token: 'code-token',
    grant: 'verification',
    expiresAt: issuedAt + DAY_MS,
  });
});

await test('the token travels in a header and never in the address', async () => {
  emptyBrowser();
  rememberPublicRecordGrant('ticket 1', 'link-key', 'access-key');
  const sent = answerWith(accepted);
  try {
    await publicRecordFetch('ticket 1', '/replies', { method: 'POST', body: { content: 'hello' } });
    assert.deepEqual(sent, [{ path: '/v1/public/tickets/ticket%201/replies', token: 'link-key' }]);
  } finally {
    mock.restoreAll();
  }
});

await test('an expired verification is dropped and the access key is tried exactly once', async () => {
  emptyBrowser();
  rememberPublicRecordGrant('retried', 'code-token', 'verification');
  rememberPublicRecordGrant('retried', 'link-key', 'access-key');
  const sent = answerWith(refused(VERIFICATION_REFUSAL), refused(VERIFICATION_REFUSAL));
  try {
    const response = await publicRecordFetch('retried');
    assert.equal(response.status, 403);
    assert.deepEqual(sent.map(({ token }) => token), ['code-token', 'link-key']);
    assert.equal(readPublicRecordToken('retried'), 'link-key');
  } finally {
    mock.restoreAll();
  }
});

await test('another refusal keeps the verification and is not retried', async () => {
  emptyBrowser();
  rememberPublicRecordGrant('refused', 'code-token', 'verification');
  rememberPublicRecordGrant('refused', 'link-key', 'access-key');
  const sent = answerWith(refused(JSON.stringify({ status: 403, code: 'PERMISSION_DENIED' })));
  try {
    await publicRecordFetch('refused');
    assert.equal(sent.length, 1);
    assert.equal(readPublicRecordToken('refused'), 'code-token');
  } finally {
    mock.restoreAll();
  }
});
