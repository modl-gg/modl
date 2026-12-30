import test from 'node:test';
import assert from 'node:assert/strict';
import type { AiConnectionInfo, AiProvider, AiSettingsState } from '@/features/settings/moderation/ai-connection/ai';
import type { ScreeningSettingsState } from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { draftOf } from '../../ai-connection/ai-connection.ts';
import {
  hostToAcknowledge,
  screeningConnections,
  screeningDraftComplete,
  screeningInput,
  screeningKindOf,
  screeningProvider,
  screeningScope,
  SCREENING_LIMIT_BOUNDS,
  sharedAiConnection,
  sharedModelDraft,
} from './screening-connection.ts';

function state(connection: Partial<ScreeningSettingsState['connection']>): ScreeningSettingsState {
  return {
    connection: {
      kind: 'none',
      hasModerationApiKey: false,
      guardBaseUrl: '',
      hasGuardKey: false,
      guardModel: null,
      aiModel: null,
      verifiedAt: null,
      resolvedScope: null,
      ...connection,
    },
    managed: { kind: false, apiKey: false, baseUrl: false, model: false },
    readiness: 'ready',
    limits: { linesPerDay: 1, tokensPerDay: 1, concurrentCalls: 1 },
    limitsVersion: 0,
    health: { lastFailure: null, pausedUntil: null, linesToday: 0, tokensToday: 0 },
    acknowledgements: [],
    acknowledgementRequirements: {},
    categories: [],
  };
}

await test('a guard model keeps its saved key only for the saved address', () => {
  const saved = state({ kind: 'guardModel', guardBaseUrl: 'http://10.0.0.5:8000/v1', hasGuardKey: true, guardModel: 'guard' });
  const guard = screeningProvider('guardModel', 'Guard');
  const connection = screeningConnections(saved, null).find((info) => info.provider === guard.id) ?? null;

  assert.equal(draftOf(guard, connection, null).storedKeyApplies, true);
  assert.equal(draftOf(guard, connection, { baseUrl: 'http://10.0.0.6:8000/v1' }).storedKeyApplies, false);
});

await test('the moderation API needs a key and sends only the key it was given', () => {
  const moderation = screeningProvider('moderationApi', 'OpenAI');
  const empty = draftOf(moderation, null, null);
  const typed = draftOf(moderation, null, { apiKey: ' sk-new ' });

  assert.equal(screeningDraftComplete('moderationApi', empty), false);
  assert.equal(screeningDraftComplete('moderationApi', typed), true);
  assert.deepEqual(screeningInput('moderationApi', typed, { apiKey: ' sk-new ' }), { kind: 'moderationApi', moderationApiKey: 'sk-new' });
});

await test('clearing a guard key sends an empty key', () => {
  const saved = state({ kind: 'guardModel', guardBaseUrl: 'http://10.0.0.5:8000/v1', hasGuardKey: true, guardModel: 'guard' });
  const guard = screeningProvider('guardModel', 'Guard');
  const edits = { apiKey: '', clearKey: true };
  const draft = draftOf(guard, screeningConnections(saved, null)[0] ?? null, edits);

  assert.deepEqual(screeningInput('guardModel', draft, edits), { kind: 'guardModel', guardKey: '' });
});

await test('a guard save sends only the fields that were edited', () => {
  const managed = state({ kind: 'guardModel', guardBaseUrl: 'http://10.0.0.5:8000/v1', hasGuardKey: false, guardModel: 'guard' });
  const guard = screeningProvider('guardModel', 'Guard');
  const saved = screeningConnections(managed, null)[0] ?? null;
  const keyOnly = { apiKey: ' sk-guard ' };
  const edited = { baseUrl: ' http://10.0.0.6:8000/v1 ', model: ' guard-2 ' };

  assert.deepEqual(screeningInput('guardModel', draftOf(guard, saved, keyOnly), keyOnly), { kind: 'guardModel', guardKey: 'sk-guard' });
  assert.deepEqual(screeningInput('guardModel', draftOf(guard, saved, edited), edited),
    { kind: 'guardModel', guardBaseUrl: 'http://10.0.0.6:8000/v1', guardModel: 'guard-2' });
});

await test('a guard model outside the network needs its host acknowledged once', () => {
  const saved = state({ kind: 'guardModel', guardBaseUrl: 'https://Guard.example/v1', guardModel: 'guard', resolvedScope: 'public' });
  const requirements = { publicScreening: 2 };
  const pending = { ...saved, acknowledgementRequirements: requirements };
  const guard = { kind: 'guardModel', baseUrl: 'https://Guard.example/v1', testedScope: 'public' } as const;
  const held = {
    ...pending,
    acknowledgements: [{ kind: 'publicScreening', textRevision: 2, acknowledgedBy: 'Owner', acknowledgedAt: null, subject: 'guard.example' }],
  } satisfies ScreeningSettingsState;

  assert.equal(hostToAcknowledge(pending, guard), 'guard.example');
  assert.equal(hostToAcknowledge(held, guard), null);
  assert.equal(hostToAcknowledge(held, { ...guard, baseUrl: 'https://other.example/v1' }), 'other.example');
  assert.equal(hostToAcknowledge(pending, { ...guard, testedScope: 'local' }), null);
  assert.equal(hostToAcknowledge(pending, { ...guard, baseUrl: 'http://10.0.0.5:8000/v1', testedScope: null }), null);
  assert.equal(hostToAcknowledge(pending, { ...guard, testedScope: null }), 'guard.example');
  assert.equal(hostToAcknowledge(pending, { ...guard, kind: 'moderationApi' }), null);
});

await test('a saved guard whose scope is unknown needs its host acknowledged even when the name looks private', () => {
  const unresolved = state({ kind: 'guardModel', guardBaseUrl: 'http://guard:8000/v1', guardModel: 'guard', resolvedScope: null });
  const local = state({ kind: 'guardModel', guardBaseUrl: 'http://guard:8000/v1', guardModel: 'guard', resolvedScope: 'local' });
  const guard = { kind: 'guardModel', baseUrl: 'http://guard:8000/v1', testedScope: null } as const;

  assert.equal(hostToAcknowledge(unresolved, guard), 'guard');
  assert.equal(hostToAcknowledge(unresolved, { ...guard, testedScope: 'local' }), null);
  assert.equal(hostToAcknowledge(unresolved, { ...guard, baseUrl: 'http://other:8000/v1' }), null);
  assert.equal(hostToAcknowledge(local, guard), null);
  assert.equal(screeningScope(local, guard), 'local');
  assert.equal(screeningScope(local, { ...guard, baseUrl: 'http://other:8000/v1' }), null);
});

const OPENAI: AiProvider = {
  id: 'openai', displayName: 'OpenAI', group: 'cloud', endpoints: [], baseUrlEditable: false, apiKeyRequired: true, keyPageUrl: null,
};
const OPENAI_CONNECTION: AiConnectionInfo = {
  provider: 'openai', baseUrl: 'https://api.openai.com/v1', hasApiKey: true, model: 'report-model', outputMode: null, verifiedAt: null,
  liveModel: null, livePrices: null, resolvedScope: 'public',
};

function aiSettings(patch: Partial<AiSettingsState>): AiSettingsState {
  return {
    providers: [OPENAI],
    activeProvider: 'openai',
    connections: [OPENAI_CONNECTION],
    managed: { provider: false, apiKey: false, model: false, baseUrl: false },
    readiness: 'ready',
    limits: { callsPerHour: 1, callsPerDay: 1, reportsPerReporterPerHour: 1, concurrentCalls: 1, maxOutputTokens: 256 },
    limitsVersion: 0,
    health: { lastSuccessAt: null, lastFailure: null, lastFailureAt: null, pausedUntil: null, callsThisHour: 0, callsToday: 0, modelWarning: null, modelRetiresOn: null },
    ...patch,
  };
}

await test('the AI moderation model needs a connected provider and its own model, and sends no address or key', () => {
  assert.equal(sharedAiConnection(aiSettings({ activeProvider: null })), null);
  assert.equal(sharedAiConnection(aiSettings({ readiness: 'keyMissing' })), null);

  const shared = sharedAiConnection(aiSettings({}));
  const provider = screeningProvider('aiModel', 'AI moderation model');
  const connection = screeningConnections(state({}), shared).find((info) => info.provider === provider.id) ?? null;
  const untouched = draftOf(provider, connection, null);
  const chosen = draftOf(provider, connection, { model: ' cheap-model ' });

  assert.equal(screeningDraftComplete('aiModel', draftOf(provider, null, { model: 'cheap-model' })), false);
  assert.equal(screeningDraftComplete('aiModel', untouched), false);
  assert.equal(screeningDraftComplete('aiModel', chosen), true);
  assert.deepEqual(screeningInput('aiModel', chosen, { model: ' cheap-model ' }), { kind: 'aiModel', aiModel: 'cheap-model' });
  assert.equal(sharedModelDraft(shared, chosen)?.provider.id, 'openai');
  assert.equal(sharedModelDraft(shared, chosen)?.storedKeyApplies, true);
  assert.equal(sharedModelDraft(null, chosen), null);
});

await test('the AI provider outside the network needs its host acknowledged for screening', () => {
  const saved = state({ kind: 'aiModel', aiModel: 'cheap-model', resolvedScope: 'public' });
  const address = { kind: 'aiModel', baseUrl: 'https://api.openai.com/v1', testedScope: 'public' } as const;

  assert.equal(hostToAcknowledge(saved, address), 'api.openai.com');
  assert.equal(hostToAcknowledge(saved, { ...address, testedScope: 'local' }), null);
});

await test('the limit bounds are the bounds of the save request', () => {
  assert.deepEqual(SCREENING_LIMIT_BOUNDS, {
    linesPerDay: { min: 1, max: 100_000_000 },
    tokensPerDay: { min: 1, max: 1_000_000_000 },
    concurrentCalls: { min: 1, max: 16 },
  });
});

await test('provider ids map back to their kind', () => {
  assert.equal(screeningKindOf('guard-model'), 'guardModel');
  assert.equal(screeningKindOf('moderation-api'), 'moderationApi');
  assert.equal(screeningKindOf('ai-model'), 'aiModel');
  assert.equal(screeningKindOf(''), 'none');
});
