import test from 'node:test';
import assert from 'node:assert/strict';

import type { ConnectedServer } from '@/features/settings/general/minecraft-servers/servers';
import { connectionProblems } from './server-details.ts';

const connection = (overrides: Partial<ConnectedServer> = {}): ConnectedServer => ({
  instanceId: 'i1',
  name: 'lobby',
  platform: 'SPIGOT',
  pluginVersion: '3.0.0',
  serverVersion: '1.21.11',
  onlinePlayers: 0,
  lastSeen: null,
  role: 'member',
  keyName: 'lobby',
  hubConnected: true,
  compatibility: 'compatible',
  features: null,
  ...overrides,
});

void test('a compatible connection has no problems', () => {
  assert.deepEqual(connectionProblems(connection()), []);
});

void test('an accepted connection of an unknown version is no problem', () => {
  assert.deepEqual(connectionProblems(connection({ compatibility: 'unknown' })), []);
});

void test('an accepted connection still names an outdated side', () => {
  assert.deepEqual(connectionProblems(connection({ compatibility: 'server-older' })), ['settings.servers.compatibilityServerOlder']);
});

void test('a refused connection says that it was refused and why', () => {
  assert.deepEqual(connectionProblems(connection({ role: 'refused', compatibility: 'plugin-older' })), ['settings.servers.refused', 'settings.servers.compatibilityPluginOlder']);
  assert.deepEqual(connectionProblems(connection({ role: 'refused', compatibility: 'unknown' })), ['settings.servers.refused', 'settings.servers.compatibilityUnknown']);
});
