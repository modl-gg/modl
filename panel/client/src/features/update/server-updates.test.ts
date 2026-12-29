import test from 'node:test';
import assert from 'node:assert/strict';

import {
  canRetryServers,
  isServerDownloading,
  listedServers,
  rolloutIsHeldBack,
  serverCondition,
  serversAheadOfPanel,
  serversLeftBehind,
  serversToUpdate,
  serverUpdateText,
  type ServerRollout,
  type ServerUpdate,
  type ServerUpdateReport,
  type ServerUpdateStage,
} from './server-updates.ts';

const report = (overrides: Partial<ServerUpdateReport> = {}): ServerUpdateReport => ({
  stage: 'current',
  version: '3.1.0',
  problem: 'other',
  requirement: null,
  ...overrides,
});

const server = (overrides: Partial<ServerUpdate> = {}): ServerUpdate => ({
  id: 'lobby-id',
  name: 'lobby',
  platform: 'SPIGOT',
  pluginVersion: '3.0.0',
  connected: true,
  report: report({ version: '3.0.0' }),
  ...overrides,
});

const at = (stage: ServerUpdateStage, overrides: Partial<ServerUpdate> = {}): ServerUpdate =>
  server({ name: stage, report: report({ stage }), ...overrides });

const following = (servers: readonly ServerUpdate[], rollout: ServerRollout | null = null) =>
  ({ currentVersion: '3.0.0', servers, rollout });

const PREPARING: ServerRollout = { version: '3.1.0', phase: 'preparing', panelReady: true, continued: false };
const RESTARTING: ServerRollout = { version: '3.1.0', phase: 'restarting', panelReady: true, continued: false };

const names = (servers: readonly ServerUpdate[]) => servers.map(({ name }) => name);

await test('without a rollout only servers that are not simply up to date are listed', () => {
  const servers = [
    server({ name: 'current' }),
    server({ name: 'silent', report: null }),
    server({ name: 'older', pluginVersion: '2.9.0', report: null }),
    server({ name: 'never seen', pluginVersion: '', connected: false, report: null }),
    at('restart'),
    at('unknown'),
  ];
  assert.deepEqual(names(listedServers(following(servers))), ['older', 'restart', 'unknown']);
});

await test('a rollout lists every known server', () => {
  const servers = [server(), server({ name: 'never seen', pluginVersion: '', connected: false, report: null })];
  assert.deepEqual(listedServers(following(servers, PREPARING)), servers);
});

await test('each report of a connected server is its condition', () => {
  for (const stage of ['downloading', 'ready', 'restart', 'unknown'] as const) {
    assert.equal(serverCondition(at(stage), following([], PREPARING)), stage);
    assert.equal(serverCondition(at(stage), following([])), stage);
  }
  for (const stage of ['blocked', 'failed'] as const) {
    assert.equal(serverCondition(at(stage), following([])), 'problem');
    assert.equal(serverCondition(at(stage, { connected: false }), following([], PREPARING)), 'problem');
  }
});

await test('a server is up to date once it runs the version of the rollout, or of the panel without one', () => {
  assert.equal(serverCondition(server(), following([])), 'updated');
  assert.equal(serverCondition(server({ pluginVersion: '3.1.0', report: null }), following([], RESTARTING)), 'updated');
  assert.equal(serverCondition(server(), following([], PREPARING)), 'waiting');
  assert.equal(serverCondition(server({ report: null }), following([], PREPARING)), 'unknown');
});

await test('a server on another version that reports no update says only that', () => {
  assert.equal(serverCondition(server({ pluginVersion: '2.9.0', report: null }), following([])), 'otherVersion');
  assert.equal(serverCondition(server({ pluginVersion: '3.0.4' }), following([])), 'otherVersion');
});

await test('a server that is not connected says so, whatever it reported last', () => {
  for (const stage of ['current', 'downloading', 'ready', 'restart', 'unknown'] as const) {
    assert.equal(serverCondition(at(stage, { connected: false }), following([], PREPARING)), 'disconnected');
  }
  assert.equal(serverCondition(server({ connected: false, pluginVersion: '2.9.0', report: null }), following([])), 'disconnected');
});

await test('continuing leaves every server behind that is not prepared for the version of the rollout', () => {
  const servers = [
    server(),
    at('downloading'),
    at('ready'),
    at('blocked'),
    at('failed'),
    at('unknown'),
    at('ready', { name: 'offline', connected: false }),
    server({ name: 'silent', report: null }),
    at('restart', { name: 'going back', report: report({ stage: 'restart', version: '2.9.0' }) }),
    server({ name: 'done', pluginVersion: '3.1.0' }),
  ];
  assert.deepEqual(names(serversLeftBehind(following(servers, PREPARING))),
    ['lobby', 'downloading', 'blocked', 'failed', 'unknown', 'offline', 'silent', 'going back']);
});

await test('a preparing rollout is held back by servers that cannot get ready by themselves', () => {
  const stuck = [at('blocked'), at('failed'), at('unknown'), at('ready', { connected: false }), server({ report: null })];
  for (const one of stuck) {
    assert.equal(rolloutIsHeldBack(following([server(), one], PREPARING)), true);
    assert.equal(rolloutIsHeldBack(following([one])), false);
  }
  assert.equal(rolloutIsHeldBack(following([server(), at('downloading'), at('ready')], PREPARING)), false);
});

await test('a restarting rollout is held back only by servers with a problem, until the owner continues without them', () => {
  for (const stuck of [at('blocked'), at('failed')]) {
    assert.equal(rolloutIsHeldBack(following([server(), stuck], RESTARTING)), true);
    assert.equal(rolloutIsHeldBack(following([server(), stuck], { ...RESTARTING, continued: true })), false);
  }
  for (const restarting of [at('restart'), at('restart', { connected: false }), at('downloading')]) {
    assert.equal(rolloutIsHeldBack(following([restarting], RESTARTING)), false);
  }
});

await test('servers can try again once one of them failed or is blocked, with or without a rollout', () => {
  for (const rollout of [null, PREPARING, RESTARTING]) {
    assert.equal(canRetryServers(following([server(), at('failed')], rollout)), true);
    assert.equal(canRetryServers(following([at('blocked')], rollout)), true);
    assert.equal(canRetryServers(following([server(), at('downloading'), at('restart')], rollout)), false);
  }
});

await test('cancelling concerns the servers that already run the new version', () => {
  const servers = [server(), server({ name: 'survival', pluginVersion: '3.1.0' })];
  assert.deepEqual(names(serversAheadOfPanel(following(servers, RESTARTING))), ['survival']);
  assert.deepEqual(serversAheadOfPanel(following([server()], RESTARTING)), []);
  assert.deepEqual(serversAheadOfPanel(following(servers)), []);
});

await test('an update names the known servers on another version', () => {
  const servers = [server(), server({ name: 'done', pluginVersion: '3.1.0' }), server({ name: 'never seen', pluginVersion: '' })];
  assert.deepEqual(names(serversToUpdate(servers, '3.1.0')), ['lobby']);
});

await test('only a connected server downloads', () => {
  assert.equal(isServerDownloading([server(), at('downloading')]), true);
  assert.equal(isServerDownloading([at('downloading', { connected: false }), at('restart'), at('failed')]), false);
});

await test('an unmet requirement names what the server needs and has', () => {
  const needs = (name: string, needed: string, installed: string | null) =>
    serverUpdateText(at('blocked', { report: report({ stage: 'blocked', problem: 'requirementUnmet', requirement: { name, needed, installed } }) }), 'problem');
  assert.deepEqual(needs('Java', '21', '17'), { key: 'settings.updates.requirement.older', values: { name: 'Java', needed: '21', installed: '17' } });
  assert.deepEqual(needs('PacketEvents', '>2.15.1', '2.15.0'),
    { key: 'settings.updates.requirement.newer', values: { name: 'PacketEvents', needed: '2.15.1', installed: '2.15.0' } });
  assert.deepEqual(needs('someday', '4', null), { key: 'settings.updates.requirement.missing', values: { name: 'someday', needed: '4' } });
});

await test('an unmet requirement without its name reads like any unknown problem', () => {
  const unnamed = at('blocked', { report: report({ stage: 'blocked', problem: 'requirementUnmet' }) });
  assert.equal(serverUpdateText(unnamed, 'problem').key, 'settings.updates.problem.other');
});
