import test from 'node:test';
import assert from 'node:assert/strict';

import type { AiModerationConfig, VersionedAiModeration } from '@/features/settings/tickets/ai-moderation/ai-moderation-settings';
import { aiModerationSave, type AiModerationPatches } from './ai-moderation-save.ts';

const CONFIG: AiModerationConfig = {
  enableAIReview: false,
  enableAutomatedActions: false,
  aiPunishmentConfigs: { 8: { id: '8', name: 'Chat Abuse', aiDescription: 'insults', enabled: true } },
  voice: { reportTranscription: 'off', analyzeVoiceReports: false, allowAutomatedActionsFromVoice: false },
  acknowledgeReportTranscription: false,
};

function snapshot(version: number, value: AiModerationConfig = CONFIG): VersionedAiModeration {
  return {
    value,
    version,
    readiness: {
      transcriptionReady: true,
      voiceAnalysisReady: true,
      voiceActionsSupported: true,
      reportTranscriptionAcknowledged: true,
      acknowledgementRequirements: {},
    },
  };
}

function server(stored: VersionedAiModeration): { patches: AiModerationPatches; sent: string[] } {
  const sent: string[] = [];
  let current = stored;
  const accept = async (route: string, base: VersionedAiModeration, merged: AiModerationConfig): Promise<VersionedAiModeration> => {
    sent.push(`${route}@${String(base.version)}`);
    if (base.version !== current.version) {
      return Promise.reject(new Error('stale'));
    }
    current = snapshot(current.version + 1, merged);
    return Promise.resolve(current);
  };
  return {
    sent,
    patches: {
      dataFlow: async (base, value) => accept('dataFlow', base, {
        ...current.value,
        voice: { ...value.voice, allowAutomatedActionsFromVoice: current.value.voice.allowAutomatedActionsFromVoice },
      }),
      policy: async (base, value) => accept('policy', base, {
        ...value,
        voice: { ...current.value.voice, allowAutomatedActionsFromVoice: value.voice.allowAutomatedActionsFromVoice },
        acknowledgeReportTranscription: false,
      }),
    },
  };
}

await test('a policy change is sent with the version the draft started from, so a newer save is not overwritten', async () => {
  const { patches, sent } = server(snapshot(6, { ...CONFIG, enableAutomatedActions: true }));

  await assert.rejects(aiModerationSave(patches)(snapshot(5), { ...CONFIG, enableAIReview: true }), /stale/);

  assert.deepEqual(sent, ['policy@5']);
});

await test('a policy change never sends the data flow route when the stored mode changed meanwhile', async () => {
  const { patches, sent } = server(snapshot(6, { ...CONFIG, voice: { ...CONFIG.voice, reportTranscription: 'auto' } }));

  await assert.rejects(aiModerationSave(patches)(snapshot(5), { ...CONFIG, enableAIReview: true }), /stale/);

  assert.deepEqual(sent, ['policy@5']);
});

await test('a value equal to an outdated draft base is still checked against the stored version', async () => {
  const { patches, sent } = server(snapshot(6, { ...CONFIG, enableAIReview: true }));

  await assert.rejects(aiModerationSave(patches)(snapshot(5), CONFIG), /stale/);

  assert.deepEqual(sent, ['policy@5']);
});

await test('a data flow change alone sends only the data flow route', async () => {
  const { patches, sent } = server(snapshot(5));
  const value: AiModerationConfig = { ...CONFIG, voice: { ...CONFIG.voice, reportTranscription: 'auto' } };

  const saved = await aiModerationSave(patches)(snapshot(5), value);

  assert.deepEqual(sent, ['dataFlow@5']);
  assert.equal(saved.version, 6);
});

await test('a policy change follows a data flow change on the version it returned', async () => {
  const { patches, sent } = server(snapshot(5));
  const value: AiModerationConfig = { ...CONFIG, enableAIReview: true, voice: { ...CONFIG.voice, analyzeVoiceReports: true } };

  const saved = await aiModerationSave(patches)(snapshot(5), value);

  assert.deepEqual(sent, ['dataFlow@5', 'policy@6']);
  assert.deepEqual(saved.value, value);
});

await test('a new acknowledgement alone sends the data flow route', async () => {
  const { patches, sent } = server(snapshot(5));
  const base = snapshot(5);
  const unacknowledged = { ...base, readiness: { ...base.readiness, reportTranscriptionAcknowledged: false } };

  await aiModerationSave(patches)(unacknowledged, { ...CONFIG, acknowledgeReportTranscription: true });

  assert.deepEqual(sent, ['dataFlow@5']);
});
