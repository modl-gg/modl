import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { create, fromJson, type JsonObject, type MessageInitShape } from '@bufbuild/protobuf';
import i18next from 'i18next';
import { ServerUpdateProblem, ServerUpdateStatus } from '@proto/modl/v1/servers_pb.ts';
import {
  InstallAvailability,
  InstallPhase,
  ServerRolloutPhase,
  UpdateStatusResponseSchema,
} from '@proto/modl/v1/updates_pb.ts';

import { serverCondition, serverUpdateText } from '../../lib/server-updates.ts';
import { READ_OPTS } from '../../lib/proto-fetch.ts';
import { z } from '../../lib/zod.ts';
import { toUpdateStatus, updateRefreshInterval } from './updates.ts';

const LATER_VALUE = 99;
const INSTALLING_REFRESH_MS = 2_000;
const ROLLOUT_REFRESH_MS = 15_000;
const IDLE_REFRESH_MS = 300_000;

const englishLocale = z.record(z.string(), z.unknown()).parse(
  JSON.parse(readFileSync(new URL('../../locales/en.json', import.meta.url), 'utf8')),
);
await i18next.init({
  lng: 'en',
  resources: { en: { translation: englishLocale } },
  interpolation: { escapeValue: false },
});

type StatusFields = MessageInitShape<typeof UpdateStatusResponseSchema>;

const statusOf = (fields: StatusFields) => toUpdateStatus(create(UpdateStatusResponseSchema, { currentVersion: '3.0.0', ...fields }));

function valuesOf(values: Readonly<Record<string, number | string>>): number[] {
  return Object.values(values).filter((value) => typeof value === 'number');
}

function textOf(status: number, problem: number | null = null, rollout: JsonObject = {}): string {
  const response = toUpdateStatus(fromJson(UpdateStatusResponseSchema, {
    currentVersion: '3.0.0',
    servers: [{
      name: 'lobby',
      platform: 'SPIGOT',
      pluginVersion: '3.0.0',
      connected: true,
      update: { status, version: '3.1.0', ...(problem === null ? {} : { problem }) },
    }],
    ...rollout,
  }, READ_OPTS));
  const [server] = response.servers;
  assert.ok(server);
  const { key, values } = serverUpdateText(server, serverCondition(server, response));
  assert.ok(i18next.exists(key), key);
  const text = i18next.t(key, values);
  assert.equal(text.includes('{{'), false, key);
  return text;
}

await test('every update status has its own text, a later one included', () => {
  const rollout = { rollout: { version: '3.1.0', phase: 'SERVER_ROLLOUT_PHASE_PREPARING' } };
  const problems: readonly number[] = [ServerUpdateStatus.BLOCKED, ServerUpdateStatus.FAILED];
  const withoutProblem = [...valuesOf(ServerUpdateStatus), LATER_VALUE].filter((status) => !problems.includes(status));
  const texts = withoutProblem.map((status) => textOf(status, null, rollout));
  assert.deepEqual(texts, ['Unknown status', 'Waiting', 'Downloading', 'Ready', 'Restart to finish', 'Unknown status']);
});

await test('every problem has its own text, and a later one the general text', () => {
  const withoutOwnText: readonly number[] = [ServerUpdateProblem.UNSPECIFIED, ServerUpdateProblem.REQUIREMENT_UNMET];
  const problems = valuesOf(ServerUpdateProblem).filter((problem) => !withoutOwnText.includes(problem));
  const general = textOf(ServerUpdateStatus.BLOCKED);
  const texts = problems.map((problem) => textOf(ServerUpdateStatus.BLOCKED, problem));
  assert.equal(new Set([general, ...texts]).size, problems.length + 1);
  assert.equal(textOf(ServerUpdateStatus.FAILED, LATER_VALUE), general);
  assert.equal(textOf(ServerUpdateStatus.FAILED, ServerUpdateProblem.START_FAILED), 'modl 3.1.0 did not start');
});

await test('an unmet requirement reads in one phrase', () => {
  const phrase = (needed: string, installed?: string) => {
    const status = statusOf({
      servers: [{
        pluginVersion: '3.0.0',
        connected: true,
        update: {
          status: ServerUpdateStatus.BLOCKED,
          version: '3.1.0',
          problem: ServerUpdateProblem.REQUIREMENT_UNMET,
          requirement: { name: 'java', needed, ...(installed === undefined ? {} : { installed }) },
        },
        requirementLabel: 'Java',
      }],
    });
    const [server] = status.servers;
    assert.ok(server);
    const { key, values } = serverUpdateText(server, serverCondition(server, status));
    return i18next.t(key, values);
  };
  assert.equal(phrase('21', '17'), 'Needs Java 21, has 17');
  assert.equal(phrase('>21', '20'), 'Needs Java newer than 21, has 20');
  assert.equal(phrase('21'), 'Needs Java 21');
});

await test('the rollout keeps its version, its phase, and whether the panel is ready', () => {
  assert.equal(statusOf({}).rollout, null);
  assert.deepEqual(statusOf({ rollout: { version: '3.1.0', phase: ServerRolloutPhase.PREPARING } }).rollout,
    { version: '3.1.0', phase: 'preparing', panelReady: false, continued: false });
  assert.deepEqual(statusOf({ rollout: { version: '3.1.0', phase: ServerRolloutPhase.RESTARTING, panelReady: true, continued: true } }).rollout,
    { version: '3.1.0', phase: 'restarting', panelReady: true, continued: true });
});

await test('an update with the servers can be installed, and one the plugin cannot install asks for a newer installer', () => {
  const availabilityOf = (installAvailability: InstallAvailability) => statusOf({ release: { version: '3.1.0', installAvailability } }).release?.availability;
  assert.equal(availabilityOf(InstallAvailability.WITH_SERVERS), 'withServers');
  assert.equal(availabilityOf(InstallAvailability.PLUGIN_JAR_REQUIRED), 'requirement');
});

await test('automatic patches are read with whether this installation supports them', () => {
  const { automaticPatches, automaticPatchesSupported } = statusOf({ settings: { automaticPatches: true, automaticPatchesSupported: true } });
  assert.deepEqual({ automaticPatches, automaticPatchesSupported }, { automaticPatches: true, automaticPatchesSupported: true });
  assert.equal(statusOf({}).automaticPatchesSupported, false);
});

await test('the status refreshes fast while something downloads or installs, and calmly while a rollout waits', () => {
  const downloading = { pluginVersion: '3.0.0', connected: true, update: { status: ServerUpdateStatus.DOWNLOADING, version: '3.0.1' } };
  assert.equal(updateRefreshInterval(undefined), IDLE_REFRESH_MS);
  assert.equal(updateRefreshInterval(statusOf({})), IDLE_REFRESH_MS);
  assert.equal(updateRefreshInterval(statusOf({ install: { phase: InstallPhase.PREPARING } })), INSTALLING_REFRESH_MS);
  assert.equal(updateRefreshInterval(statusOf({ rollout: { version: '3.1.0', phase: ServerRolloutPhase.RESTARTING } })), ROLLOUT_REFRESH_MS);
  assert.equal(updateRefreshInterval(statusOf({ rollout: { version: '3.1.0' }, servers: [downloading] })), INSTALLING_REFRESH_MS);
  assert.equal(updateRefreshInterval(statusOf({ servers: [downloading] })), INSTALLING_REFRESH_MS);
});
