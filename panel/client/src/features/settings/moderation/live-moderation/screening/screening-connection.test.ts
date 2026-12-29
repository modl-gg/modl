import test from 'node:test';
import assert from 'node:assert/strict';
import type { ScreeningSettingsState } from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { draftOf } from '../../ai-connection/ai-connection.ts';
import {
  guardHostToAcknowledge,
  screeningConnections,
  screeningDraftComplete,
  screeningInput,
  screeningKindOf,
  screeningProvider,
  screeningScope,
  SCREENING_LIMIT_BOUNDS,
} from './screening-connection.ts';

function state(connection: Partial<ScreeningSettingsState['connection']>): ScreeningSettingsState {
  return {
    connection: {
      kind: 'none',
      hasModerationApiKey: false,
      guardBaseUrl: '',
      hasGuardKey: false,
      guardModel: null,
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
  const connection = screeningConnections(saved).find((info) => info.provider === guard.id) ?? null;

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
  const draft = draftOf(guard, screeningConnections(saved)[0] ?? null, edits);

  assert.deepEqual(screeningInput('guardModel', draft, edits), { kind: 'guardModel', guardKey: '' });
});

await test('a guard save sends only the fields that were edited', () => {
  const managed = state({ kind: 'guardModel', guardBaseUrl: 'http://10.0.0.5:8000/v1', hasGuardKey: false, guardModel: 'guard' });
  const guard = screeningProvider('guardModel', 'Guard');
  const saved = screeningConnections(managed)[0] ?? null;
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

  assert.equal(guardHostToAcknowledge(pending, guard), 'guard.example');
  assert.equal(guardHostToAcknowledge(held, guard), null);
  assert.equal(guardHostToAcknowledge(held, { ...guard, baseUrl: 'https://other.example/v1' }), 'other.example');
  assert.equal(guardHostToAcknowledge(pending, { ...guard, testedScope: 'local' }), null);
  assert.equal(guardHostToAcknowledge(pending, { ...guard, baseUrl: 'http://10.0.0.5:8000/v1', testedScope: null }), null);
  assert.equal(guardHostToAcknowledge(pending, { ...guard, testedScope: null }), 'guard.example');
  assert.equal(guardHostToAcknowledge(pending, { ...guard, kind: 'moderationApi' }), null);
});

await test('a saved guard whose scope is unknown needs its host acknowledged even when the name looks private', () => {
  const unresolved = state({ kind: 'guardModel', guardBaseUrl: 'http://guard:8000/v1', guardModel: 'guard', resolvedScope: null });
  const local = state({ kind: 'guardModel', guardBaseUrl: 'http://guard:8000/v1', guardModel: 'guard', resolvedScope: 'local' });
  const guard = { kind: 'guardModel', baseUrl: 'http://guard:8000/v1', testedScope: null } as const;

  assert.equal(guardHostToAcknowledge(unresolved, guard), 'guard');
  assert.equal(guardHostToAcknowledge(unresolved, { ...guard, testedScope: 'local' }), null);
  assert.equal(guardHostToAcknowledge(unresolved, { ...guard, baseUrl: 'http://other:8000/v1' }), null);
  assert.equal(guardHostToAcknowledge(local, guard), null);
  assert.equal(screeningScope(local, guard), 'local');
  assert.equal(screeningScope(local, { ...guard, baseUrl: 'http://other:8000/v1' }), null);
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
  assert.equal(screeningKindOf(''), 'none');
});
