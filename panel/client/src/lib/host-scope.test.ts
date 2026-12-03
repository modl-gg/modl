import test from 'node:test';
import assert from 'node:assert/strict';

import { isLoopbackHost, isPrivateHost } from './host-scope.ts';

type Scope = 'loopback' | 'private' | 'public';

const hosts: readonly (readonly [string, Scope])[] = [
  ['localhost', 'loopback'],
  ['a.localhost', 'loopback'],
  ['0.0.0.0', 'loopback'],
  ['[::]', 'loopback'],
  ['[::1]', 'loopback'],
  ['127.0.0.1', 'loopback'],
  ['127.1.2.3', 'loopback'],
  ['10.0.0.5', 'private'],
  ['172.16.0.2', 'private'],
  ['172.31.255.1', 'private'],
  ['192.168.1.4', 'private'],
  ['169.254.10.1', 'private'],
  ['100.64.0.9', 'private'],
  ['100.127.0.1', 'private'],
  ['[fc00::1]', 'private'],
  ['[fd00::2]', 'private'],
  ['[fe80::1]', 'private'],
  ['modl', 'private'],
  ['proxy.local', 'private'],
  ['172.15.0.1', 'public'],
  ['172.32.0.1', 'public'],
  ['100.128.0.1', 'public'],
  ['128.0.0.1', 'public'],
  ['203.0.113.7', 'public'],
  ['[2001:db8::1]', 'public'],
  ['panel.example.com', 'public'],
  ['10.example.com', 'public'],
  ['localhost.example.com', 'public'],
];

await test('hosts are classified as loopback, private, or public', () => {
  for (const [hostname, scope] of hosts) {
    assert.equal(isLoopbackHost(hostname), scope === 'loopback', hostname);
    assert.equal(isPrivateHost(hostname), scope !== 'public', hostname);
  }
});
