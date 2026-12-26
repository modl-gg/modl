import test from 'node:test';
import assert from 'node:assert/strict';

import { attachSessionKey, observeSessionResponse, readSessionKey, subscribeToSessionKeyChanges } from './panel-session.ts';

Object.defineProperty(globalThis, 'window', { configurable: true, writable: true, value: new EventTarget() });

const issued = (sessionKey: string) => new Response(JSON.stringify({ success: true, message: '', sessionKey }), { status: 200 });

async function signOut(): Promise<void> {
  await observeSessionResponse('POST', '/v1/panel/auth/logout', new Response(null, { status: 204 }), null);
}

await test('claiming the instance stores the issued session key', async () => {
  await signOut();
  await observeSessionResponse('POST', '/v1/public/setup/claim', issued('claim-key'), null);
  assert.equal(readSessionKey(), 'claim-key');
});

await test('the owner sign-in with a setup code stores the issued session key', async () => {
  await signOut();
  await observeSessionResponse('POST', '/v1/public/setup/sign-in', issued('owner-key'), null);
  assert.equal(readSessionKey(), 'owner-key');
});

await test('a rejected owner sign-in keeps the current session key', async () => {
  await observeSessionResponse('POST', '/v1/public/setup/sign-in', issued('owner-key'), null);
  await observeSessionResponse('POST', '/v1/public/setup/sign-in', new Response('{}', { status: 401 }), 'owner-key');
  assert.equal(readSessionKey(), 'owner-key');
});

await test('other public setup requests do not touch the session key', async () => {
  await observeSessionResponse('POST', '/v1/public/setup/sign-in', issued('owner-key'), null);
  await observeSessionResponse('GET', '/v1/public/setup/status', issued('ignored'), null);
  assert.equal(readSessionKey(), 'owner-key');
});

await test('the session key is sent only to panel endpoints', async () => {
  await observeSessionResponse('POST', '/v1/public/setup/sign-in', issued('owner-key'), null);
  const panelHeaders = new Headers();
  const publicHeaders = new Headers();
  assert.equal(attachSessionKey('/v1/panel/setup', panelHeaders), 'owner-key');
  assert.equal(panelHeaders.get('X-Modl-Session-Key'), 'owner-key');
  assert.equal(attachSessionKey('/v1/public/setup/status', publicHeaders), null);
  assert.equal(publicHeaders.has('X-Modl-Session-Key'), false);
});

await test('a second-factor challenge leaves the stored session key alone', async () => {
  await observeSessionResponse('POST', '/v1/public/setup/sign-in', issued('kept-key'), null);
  const challenged = new Response(JSON.stringify({ success: false, secondFactor: { challenge: 'token' } }), { status: 200 });
  await observeSessionResponse('POST', '/v1/panel/auth/password/login', challenged, null);
  assert.equal(readSessionKey(), 'kept-key');
});

await test('completing the second factor stores the issued session key', async () => {
  await signOut();
  await observeSessionResponse('POST', '/v1/panel/auth/sign-in/second-factor', issued('verified-key'), null);
  assert.equal(readSessionKey(), 'verified-key');
});

await test('a reissued session key reaches every subscriber in the same tab', async () => {
  await observeSessionResponse('POST', '/v1/panel/auth/password/login', issued('first-key'), null);
  const received: (string | null)[] = [];
  const unsubscribe = subscribeToSessionKeyChanges((sessionKey) => received.push(sessionKey));
  await observeSessionResponse('PATCH', '/v1/panel/auth/email', issued('reissued-key'), 'first-key');
  await observeSessionResponse('PATCH', '/v1/panel/auth/email', issued('reissued-key'), 'reissued-key');
  unsubscribe();
  assert.deepEqual(received, ['reissued-key']);
});

interface FakeStorageOptions {
  readonly refusesWrites?: boolean;
  readonly refusesRemovals?: boolean;
}

function windowWithStoredKey(sessionKey: string, { refusesWrites = false, refusesRemovals = false }: FakeStorageOptions): Map<string, string> {
  const stored = new Map([['modl.sessionKey', sessionKey]]);
  const localStorage = {
    getItem: (key: string) => stored.get(key) ?? null,
    setItem: (key: string, value: string) => {
      if (refusesWrites) throw new DOMException('full', 'QuotaExceededError');
      stored.set(key, value);
    },
    removeItem: (key: string) => {
      if (refusesRemovals) throw new DOMException('denied', 'SecurityError');
      stored.delete(key);
    },
  };
  Object.defineProperty(globalThis, 'window', { configurable: true, writable: true, value: Object.assign(new EventTarget(), { localStorage }) });
  return stored;
}

await test('a full storage uses the new key and forgets the stored one', async () => {
  const stored = windowWithStoredKey('old-key', { refusesWrites: true });
  await observeSessionResponse('POST', '/v1/panel/auth/password/login', issued('new-key'), null);
  assert.equal(readSessionKey(), 'new-key');
  assert.equal(stored.size, 0);
});

await test('a storage that refuses every change still uses the new key and the sign-out', async () => {
  windowWithStoredKey('old-key', { refusesWrites: true, refusesRemovals: true });
  await observeSessionResponse('POST', '/v1/panel/auth/password/login', issued('new-key'), null);
  assert.equal(readSessionKey(), 'new-key');
  await signOut();
  assert.equal(readSessionKey(), null);
});

await test('a storage that takes the key keeps it for the next visit', async () => {
  const stored = windowWithStoredKey('old-key', {});
  await observeSessionResponse('POST', '/v1/panel/auth/password/login', issued('new-key'), null);
  assert.equal(stored.get('modl.sessionKey'), 'new-key');
  assert.equal(readSessionKey(), 'new-key');
});
