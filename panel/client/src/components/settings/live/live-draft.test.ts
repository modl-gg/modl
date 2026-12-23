import test from 'node:test';
import assert from 'node:assert/strict';

import type { LiveModerationValue } from '@/hooks/data/live-moderation';
import { entriesOf, isValidLiveDraft, nextRuleId, normalizedLiveValue, wholeNumberOf } from './live-draft.ts';

const HEURISTIC = { action: 'off', threshold: 0, windowSeconds: 0 } as const;

const VALID: LiveModerationValue = {
  policy: {
    rules: {
      termLists: [{ id: 'list-1', matchMode: 'wholeWord', action: 'block', outcomeTarget: null, terms: [' slur ', '', 'slur', 'other'] }],
      allowTerms: [],
      regexRules: [],
      heuristics: {
        messageRate: HEURISTIC,
        repetition: HEURISTIC,
        similarity: HEURISTIC,
        caps: HEURISTIC,
        links: HEURISTIC,
        ipAddresses: HEURISTIC,
        newAccounts: HEURISTIC,
      },
      linkAllowlist: [],
    },
    screen: { thresholds: [{ category: 'harassment', score: 0.8 }], windowSeconds: 10 },
    escalation: {
      enabled: true,
      limits: { callsPerHour: 60, callsPerDay: 500, tokensPerDay: 1_000_000, concurrentCalls: 2, playerCooldownSeconds: 300 },
      contextLines: 20,
      contextSeconds: 120,
    },
    outcomes: {
      rules: [{ outcomeTarget: '4', mode: 'flag', maxMinutes: 15 }],
      alerts: { selfHarm: true, threats: true },
      automodTicketsPerDay: 50,
      ticketWithoutEscalation: 0.97,
      automodWebhook: false,
    },
    raid: {
      flaggedSharePercent: 5,
      flaggedFloorPlayers: 5,
      flaggedWindowSeconds: 60,
      repeatMinCharacters: 12,
      repeatPlayers: 3,
      repeatWindowSeconds: 30,
      action: 'alert',
      slowModeSeconds: 10,
      newAccountChatHold: false,
    },
  },
  dataFlow: {
    chatMode: 'measure',
    voiceMode: 'off',
    voice: { scope: 'watched', watched: { staffList: true, liveTextFlags: false, repeatedReports: false, recentMutes: false, newAccounts: false } },
  },
};

await test('a complete draft is valid', () => {
  assert.equal(isValidLiveDraft(VALID), true);
});

await test('an acting outcome needs a mute length in range', () => {
  const acting = structuredClone(VALID);
  acting.policy.outcomes.rules = [{ outcomeTarget: '4', mode: 'act', maxMinutes: null }];
  assert.equal(isValidLiveDraft(acting), false);
  acting.policy.outcomes.rules = [{ outcomeTarget: '4', mode: 'act', maxMinutes: 61 }];
  assert.equal(isValidLiveDraft(acting), false);
  acting.policy.outcomes.rules = [{ outcomeTarget: '4', mode: 'act', maxMinutes: 30 }];
  assert.equal(isValidLiveDraft(acting), true);
});

await test('an empty number field makes the draft invalid', () => {
  const cleared = structuredClone(VALID);
  cleared.policy.raid.repeatPlayers = wholeNumberOf('');
  assert.equal(isValidLiveDraft(cleared), false);
  assert.equal(wholeNumberOf(' 12 '), 12);
  assert.ok(Number.isNaN(wholeNumberOf('1.5')));
});

await test('a regex rule needs a pattern', () => {
  const blank = structuredClone(VALID);
  blank.policy.rules.regexRules = [{ id: 'regex-1', pattern: '  ', action: 'flag', outcomeTarget: null }];
  assert.equal(isValidLiveDraft(blank), false);
});

await test('saving trims, drops blank lines and duplicates, and clears unused lengths', () => {
  const normalized = normalizedLiveValue(VALID);
  assert.deepEqual(normalized.policy.rules.termLists[0]?.terms, ['slur', 'other']);
  assert.equal(normalized.policy.outcomes.rules[0]?.maxMinutes, null);
  assert.equal(normalized.policy.raid.slowModeSeconds, null);
  assert.deepEqual(entriesOf(['a', ' a ', '', 'b']), ['a', 'b']);
});

await test('new rule ids never collide with existing ones', () => {
  assert.equal(nextRuleId('list', []), 'list-1');
  assert.equal(nextRuleId('list', ['list-2']), 'list-3');
  assert.equal(nextRuleId('list', ['list-2', 'list-3']), 'list-4');
});
