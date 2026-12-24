import test from 'node:test';
import assert from 'node:assert/strict';

import type { LiveModerationValue } from '@/hooks/data/live-moderation';
import { entriesOf, isValidLiveDraft, needsVoiceAcknowledgement, nextRuleId, normalizedLiveValue, wholeNumberOf, type LiveHeuristicLimitsValue } from './live-draft.ts';

const HEURISTIC = { action: 'off', threshold: 0, windowSeconds: 0 } as const;
const UNUSED = { threshold: null, windowSeconds: null };

const LIMITS: LiveHeuristicLimitsValue = {
  messageRate: { threshold: { min: 2, max: 30 }, windowSeconds: { min: 1, max: 60 } },
  repetition: { threshold: { min: 2, max: 9 }, windowSeconds: { min: 1, max: 3600 } },
  similarity: { threshold: { min: 2, max: 9 }, windowSeconds: { min: 1, max: 3600 } },
  caps: { threshold: { min: 50, max: 100 }, windowSeconds: null },
  links: UNUSED,
  ipAddresses: UNUSED,
  newAccounts: { threshold: { min: 1, max: 720 }, windowSeconds: null },
};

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
    },
  },
  dataFlow: {
    chatMode: 'measure',
    voiceMode: 'off',
    voice: { scope: 'watched', watched: { staffList: true, liveTextFlags: false, repeatedReports: false, recentMutes: false, newAccounts: false } },
  },
  acknowledgeLiveTranscription: false,
};

await test('a complete draft is valid', () => {
  assert.equal(isValidLiveDraft(VALID, LIMITS), true);
});

await test('an acting outcome needs a mute length in range', () => {
  const acting = structuredClone(VALID);
  acting.policy.outcomes.rules = [{ outcomeTarget: '4', mode: 'act', maxMinutes: null }];
  assert.equal(isValidLiveDraft(acting, LIMITS), false);
  acting.policy.outcomes.rules = [{ outcomeTarget: '4', mode: 'act', maxMinutes: 61 }];
  assert.equal(isValidLiveDraft(acting, LIMITS), false);
  acting.policy.outcomes.rules = [{ outcomeTarget: '4', mode: 'act', maxMinutes: 30 }];
  assert.equal(isValidLiveDraft(acting, LIMITS), true);
});

await test('an empty number field makes the draft invalid', () => {
  const cleared = structuredClone(VALID);
  cleared.policy.raid.repeatPlayers = wholeNumberOf('');
  assert.equal(isValidLiveDraft(cleared, LIMITS), false);
  assert.equal(wholeNumberOf(' 12 '), 12);
  assert.ok(Number.isNaN(wholeNumberOf('1.5')));
});

await test('a regex rule needs a pattern', () => {
  const blank = structuredClone(VALID);
  blank.policy.rules.regexRules = [{ id: 'regex-1', pattern: '  ', action: 'flag', outcomeTarget: null }];
  assert.equal(isValidLiveDraft(blank, LIMITS), false);
});

await test('a heuristic is checked only against the bounds it uses, and only while it is on', () => {
  const caps = structuredClone(VALID);
  caps.policy.rules.heuristics.caps = { action: 'block', threshold: 20, windowSeconds: 0 };
  assert.equal(isValidLiveDraft(caps, LIMITS), false);
  caps.policy.rules.heuristics.caps = { action: 'block', threshold: 70, windowSeconds: 0 };
  assert.equal(isValidLiveDraft(caps, LIMITS), true);
  caps.policy.rules.heuristics.links = { action: 'block', threshold: 0, windowSeconds: 0 };
  assert.equal(isValidLiveDraft(caps, LIMITS), true);
  caps.policy.rules.heuristics.messageRate = { action: 'off', threshold: 0, windowSeconds: 0 };
  assert.equal(isValidLiveDraft(caps, LIMITS), true);
  caps.policy.rules.heuristics.messageRate = { action: 'warn', threshold: 5, windowSeconds: 90 };
  assert.equal(isValidLiveDraft(caps, LIMITS), false);
});

await test('saving trims, drops blank lines and duplicates, and clears unused lengths', () => {
  const normalized = normalizedLiveValue(VALID);
  assert.deepEqual(normalized.policy.rules.termLists[0]?.terms, ['slur', 'other']);
  assert.equal(normalized.policy.outcomes.rules[0]?.maxMinutes, null);
  assert.deepEqual(entriesOf(['a', ' a ', '', 'b']), ['a', 'b']);
});

await test('only turning voice on without a recorded acknowledgement asks for one', () => {
  assert.equal(needsVoiceAcknowledgement('off', 'measure', false), true);
  assert.equal(needsVoiceAcknowledgement('off', 'observe', true), false);
  assert.equal(needsVoiceAcknowledgement('measure', 'observe', false), false);
  assert.equal(needsVoiceAcknowledgement('off', 'off', false), false);
});

await test('new rule ids never collide with existing ones', () => {
  assert.equal(nextRuleId('list', []), 'list-1');
  assert.equal(nextRuleId('list', ['list-2']), 'list-3');
  assert.equal(nextRuleId('list', ['list-2', 'list-3']), 'list-4');
});
