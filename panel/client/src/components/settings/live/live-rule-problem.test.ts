import test from 'node:test';
import assert from 'node:assert/strict';
import { ApiHttpError } from '@/lib/http-error';
import { liveRuleProblem } from './live-rule-problem.ts';

function refused(field: string, code = 'LIVE_RULE_INVALID'): ApiHttpError {
  return new ApiHttpError(400, 'Bad Request', JSON.stringify({ code, message: 'refused', fieldViolations: [{ field, message: 'the reason', code: 'TOO_LONG' }] }));
}

await test('a refused list or pattern is found by its row', () => {
  assert.deepEqual(liveRuleProblem(refused('rules.regex_rules[2]')), { section: 'regexRules', row: 3, heuristic: null, problem: 'the reason' });
  assert.deepEqual(liveRuleProblem(refused('rules.term_lists[0].terms[4]')), { section: 'termLists', row: 1, heuristic: null, problem: 'the reason' });
  assert.deepEqual(liveRuleProblem(refused('rules.term_lists')), { section: 'termLists', row: null, heuristic: null, problem: 'the reason' });
});

await test('a refused allowed term, heuristic, or host is found by its section', () => {
  assert.deepEqual(liveRuleProblem(refused('rules.allow_terms[7]')), { section: 'termLists', row: null, heuristic: null, problem: 'the reason' });
  assert.deepEqual(liveRuleProblem(refused('rules.heuristics.message_rate')),
    { section: 'heuristics', row: null, heuristic: 'messageRate', problem: 'the reason' });
  assert.deepEqual(liveRuleProblem(refused('rules.heuristics.link_allowlist[0]')),
    { section: 'heuristics', row: null, heuristic: null, problem: 'the reason' });
});

await test('other refusals and unknown fields name no rule', () => {
  assert.equal(liveRuleProblem(refused('rules.regex_rules[2]', 'LIVE_LIMITS_INVALID')), null);
  assert.equal(liveRuleProblem(refused('rules.sounds[2]')), null);
  assert.equal(liveRuleProblem(new ApiHttpError(400, 'Bad Request', JSON.stringify({ code: 'LIVE_RULE_INVALID' }))), null);
});
