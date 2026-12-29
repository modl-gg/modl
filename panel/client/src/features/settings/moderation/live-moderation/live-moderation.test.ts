import test from 'node:test';
import assert from 'node:assert/strict';

import { canonicalOutcomeRules, type LiveOutcomeRuleValue } from './live-moderation.ts';

await test('outcome rules are compared in one form: only acting rules, ordered by their target', () => {
  const chat: LiveOutcomeRuleValue = { outcomeTarget: 'a', mode: 'act', maxMinutes: 30 };
  const threats: LiveOutcomeRuleValue = { outcomeTarget: 'b', mode: 'act', maxMinutes: 60 };
  const flagged: LiveOutcomeRuleValue = { outcomeTarget: 'c', mode: 'flag', maxMinutes: null };
  const chosen = [threats, flagged, chat];

  assert.deepEqual(canonicalOutcomeRules(chosen), [chat, threats]);
  assert.deepEqual(chosen, [threats, flagged, chat]);
});
