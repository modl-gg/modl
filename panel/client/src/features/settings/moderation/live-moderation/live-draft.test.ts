import test from 'node:test';
import assert from 'node:assert/strict';

import type { LiveModerationValue, LiveOutcomesValue, LiveTermListValue } from '@/features/settings/moderation/live-moderation/live-moderation';
import type { ScreeningKindId } from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { sameValue } from '@/features/settings/save/settings-save-model';
import {
  allowTermsProblem,
  entriesOf,
  clampedTo,
  isValidLiveDraft,
  liveDraftProblems,
  linkAllowlistProblem,
  needsVoiceAcknowledgement,
  nextRuleId,
  normalizedLiveValue,
  termListProblemOf,
  termListProblems,
  visibleLiveValue,
  wholeNumberOf,
  withRule,
  withoutRule,
  type LiveDraftProblems,
  withOutcomeRule,
  type LiveHeuristicLimitsValue,
} from './live-draft.ts';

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
      rules: [{ outcomeTarget: '4', mode: 'act', maxMinutes: 15 }],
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

await test('saving trims and drops blank lines and duplicates', () => {
  const normalized = normalizedLiveValue(VALID);
  assert.deepEqual(normalized.policy.rules.termLists[0]?.terms, ['slur', 'other']);
  assert.deepEqual(entriesOf(['a', ' a ', '', 'b']), ['a', 'b']);
});

await test('running voice without a current acknowledgement asks the owner for one', () => {
  assert.equal(needsVoiceAcknowledgement('measure', false, true), true);
  assert.equal(needsVoiceAcknowledgement('observe', false, true), true);
  assert.equal(needsVoiceAcknowledgement('observe', true, true), false);
  assert.equal(needsVoiceAcknowledgement('off', false, true), false);
  assert.equal(needsVoiceAcknowledgement('observe', false, false), false);
});

function outcomesWith(rules: LiveOutcomesValue['rules']): LiveOutcomesValue {
  return { ...VALID.policy.outcomes, rules };
}

await test('switching an outcome to act and back to flag leaves nothing to save', () => {
  const none = outcomesWith([]);
  assert.ok(sameValue(withOutcomeRule(withOutcomeRule(none, '4', 'act', 15), '4', 'flag', 15), none));
  const other = outcomesWith([{ outcomeTarget: '9', mode: 'act', maxMinutes: 30 }]);
  assert.ok(sameValue(withOutcomeRule(withOutcomeRule(other, '4', 'act', 15), '4', 'flag', 15), other));
});

await test('changing a length and back leaves nothing to save, whatever the place of the rule', () => {
  const stored = outcomesWith([
    { outcomeTarget: '4', mode: 'act', maxMinutes: 15 },
    { outcomeTarget: '9', mode: 'act', maxMinutes: 30 },
  ]);
  for (const [target, minutes] of [['4', 15], ['9', 30]] as const) {
    const changed = withOutcomeRule(stored, target, 'act', 60);
    assert.ok(!sameValue(changed, stored));
    assert.ok(sameValue(withOutcomeRule(changed, target, 'act', minutes), stored));
  }
});

function termList(id: string, terms: string[]): LiveTermListValue {
  return { id, matchMode: 'wholeWord', action: 'flag', outcomeTarget: null, terms };
}

function words(prefix: string, count: number): string[] {
  return Array.from({ length: count }, (_, index) => `${prefix}${String(index)}`);
}

await test('the terms of all lists share one limit', () => {
  assert.deepEqual(termListProblems([termList('a', words('a', 1_000))]), [null]);
  assert.deepEqual(termListProblems([termList('a', words('a', 1_001))]), [{ kind: 'tooMany', max: 1_000 }]);
  assert.deepEqual(termListProblems([termList('a', words('a', 600)), termList('b', []), termList('c', words('c', 600))]), [
    { kind: 'tooMany', max: 1_000 },
    null,
    { kind: 'tooMany', max: 1_000 },
  ]);
  const over = structuredClone(VALID);
  over.policy.rules.termLists = [termList('a', words('a', 600)), termList('b', words('b', 600))];
  assert.equal(isValidLiveDraft(over, LIMITS), false);
});

await test('a term is measured in characters, not in code units', () => {
  const long = 'a'.repeat(65);
  assert.deepEqual(termListProblems([termList('a', ['fine', long]), termList('b', ['fine'])]), [{ kind: 'tooLong', entry: long, max: 64 }, null]);
  assert.deepEqual(termListProblems([termList('a', ['\u{1F600}'.repeat(64)])]), [null]);
});

await test('allowed terms and link hosts have limits of their own', () => {
  assert.equal(allowTermsProblem(words('a', 1_000)), null);
  assert.deepEqual(allowTermsProblem(words('a', 1_001)), { kind: 'tooMany', max: 1_000 });
  assert.equal(linkAllowlistProblem(words('host', 200)), null);
  assert.deepEqual(linkAllowlistProblem(words('host', 201)), { kind: 'tooMany', max: 200 });
});

await test('a list is measured together with the other lists it is saved with', () => {
  const lists = [termList('a', words('a', 600)), termList('b', words('b', 100))];
  assert.equal(termListProblemOf(lists, termList('b', words('b', 400))), null);
  assert.deepEqual(termListProblemOf(lists, termList('b', words('b', 401))), { kind: 'tooMany', max: 1_000 });
  assert.deepEqual(termListProblemOf(lists, termList('c', words('c', 301))), { kind: 'tooMany', max: 1_000 });
});

await test('a rule is replaced in place, added at the end, and removed by its id', () => {
  const lists = [termList('a', ['one']), termList('b', ['two'])];
  assert.deepEqual(withRule(lists, termList('a', ['three'])).map(({ id, terms }) => [id, terms]), [['a', ['three']], ['b', ['two']]]);
  assert.deepEqual(withRule(lists, termList('c', ['four'])).map(({ id }) => id), ['a', 'b', 'c']);
  assert.deepEqual(withoutRule(lists, 'a').map(({ id }) => id), ['b']);
});

await test('a number that is out of range or missing moves to the nearest bound', () => {
  const range = { min: 5, max: 60 };
  assert.deepEqual([4, 5, 30, 61, Number.NaN].map((value) => clampedTo(value, range)), [5, 5, 30, 60, 5]);
});

await test('a problem is reported for the tab that shows it', () => {
  const cases: readonly [keyof LiveDraftProblems, (draft: LiveModerationValue) => void][] = [
    ['rules', (draft) => { draft.policy.rules.regexRules = [{ id: 'regex-1', pattern: '', action: 'flag', outcomeTarget: null }]; }],
    ['ai', (draft) => { draft.policy.escalation.contextLines = Number.NaN; }],
    ['actions', (draft) => { draft.policy.raid.repeatPlayers = Number.NaN; }],
  ];
  for (const [tab, spoil] of cases) {
    const draft = structuredClone(VALID);
    spoil(draft);
    assert.deepEqual(liveDraftProblems(draft, LIMITS), { rules: false, ai: false, actions: false, [tab]: true });
  }
});

interface HiddenCase {
  readonly name: string;
  readonly spoil: (draft: LiveModerationValue) => void;
  readonly hide: (draft: LiveModerationValue) => void;
  readonly hiddenKind?: ScreeningKindId;
}

const HIDDEN: readonly HiddenCase[] = [
  {
    name: 'raid limits while chat is off',
    spoil: (draft) => {
      draft.dataFlow.voiceMode = 'observe';
      draft.policy.raid.repeatPlayers = Number.NaN;
    },
    hide: (draft) => { draft.dataFlow.chatMode = 'off'; },
  },
  {
    name: 'escalation limits while escalation is off',
    spoil: (draft) => {
      draft.policy.escalation.contextLines = 0;
      draft.policy.escalation.contextSeconds = 0;
      draft.policy.escalation.limits.callsPerHour = Number.NaN;
    },
    hide: (draft) => { draft.policy.escalation.enabled = false; },
  },
  {
    name: 'the ticket score without a moderation API',
    spoil: (draft) => { draft.policy.outcomes.ticketWithoutEscalation = Number.NaN; },
    hide: () => undefined,
    hiddenKind: 'guardModel',
  },
];

await test('an invalid number blocks Save only while it is shown', () => {
  for (const { name, spoil, hide, hiddenKind = 'moderationApi' } of HIDDEN) {
    const draft = structuredClone(VALID);
    spoil(draft);
    assert.equal(isValidLiveDraft(visibleLiveValue(draft, VALID, 'moderationApi'), LIMITS), false, `${name}, shown`);
    hide(draft);
    const saved = visibleLiveValue(draft, VALID, hiddenKind);
    assert.equal(isValidLiveDraft(saved, LIMITS), true, `${name}, hidden`);
    assert.ok(sameValue({ ...saved.policy, escalation: { ...saved.policy.escalation, enabled: true } }, VALID.policy), `${name}, saved as stored`);
    assert.equal(saved.policy.escalation.enabled, draft.policy.escalation.enabled, `${name}, keeps the switch`);
  }
});

await test('rules, screening, and outcomes set up while chat and voice are off are checked and saved', () => {
  const draft = structuredClone(VALID);
  draft.dataFlow.chatMode = 'off';
  draft.dataFlow.voiceMode = 'off';
  draft.policy.rules.allowTerms = ['scunthorpe'];
  draft.policy.screen.windowSeconds += 1;
  draft.policy.outcomes.automodTicketsPerDay += 1;
  assert.ok(sameValue(visibleLiveValue(draft, VALID, 'moderationApi').policy, draft.policy));
  draft.policy.screen.windowSeconds = 0;
  assert.equal(isValidLiveDraft(visibleLiveValue(draft, VALID, 'moderationApi'), LIMITS), false);
});

await test('new rule ids never collide with existing ones', () => {
  assert.equal(nextRuleId('list', []), 'list-1');
  assert.equal(nextRuleId('list', ['list-2']), 'list-3');
  assert.equal(nextRuleId('list', ['list-2', 'list-3']), 'list-4');
});
