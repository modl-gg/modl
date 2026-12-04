import test from 'node:test';
import assert from 'node:assert/strict';

import { canUsePasskeysAt } from './passkeys.ts';

const secure = (hostname: string) => ({ hostname, secureContext: true });

await test('passkeys are offered on the Panel URL host in a secure context', () => {
  assert.equal(canUsePasskeysAt(secure('panel.example.com'), 'panel.example.com'), true);
  assert.equal(canUsePasskeysAt(secure('Panel.Example.com'), 'panel.example.com'), true);
  assert.equal(canUsePasskeysAt(secure('localhost'), 'localhost'), true);
});

await test('a Panel URL on an IP address has no relying party, so no passkeys anywhere', () => {
  assert.equal(canUsePasskeysAt(secure('127.0.0.1'), ''), false);
  assert.equal(canUsePasskeysAt(secure('localhost'), ''), false);
});

await test('another host than the Panel URL cannot use its passkeys', () => {
  assert.equal(canUsePasskeysAt(secure('localhost'), 'panel.example.com'), false);
  assert.equal(canUsePasskeysAt(secure('127.0.0.1'), 'localhost'), false);
  assert.equal(canUsePasskeysAt(secure('sub.panel.example.com'), 'panel.example.com'), false);
});

await test('an insecure page or an unknown page never offers passkeys', () => {
  assert.equal(canUsePasskeysAt({ hostname: 'panel.example.com', secureContext: false }, 'panel.example.com'), false);
  assert.equal(canUsePasskeysAt(null, 'panel.example.com'), false);
});
