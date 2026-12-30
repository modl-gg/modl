import {
  LiveEscalationSettingsSchema,
  LiveOutcomeRuleSchema,
  LiveOutcomeSettingsSchema,
  LiveRaidSettingsSchema,
  LiveRuleTestRequestSchema,
  LiveScreenSettingsSchema,
  LiveUsageLimitsSchema,
} from '@proto/modl/v1/live_moderation_panel_pb.ts';
import { LiveHeuristicsSchema, LiveRegexRuleSchema, LiveRulesSchema, LiveTermListSchema } from '@proto/modl/v1/live_moderation_pb.ts';
import {
  canonicalOutcomeRules,
  LIVE_HEURISTIC_IDS,
  type LiveHeuristicBoundsValue,
  type LiveHeuristicId,
  type LiveHeuristicValue,
  type LiveModerationValue,
  type LiveOutcomeModeId,
  type LiveOutcomesValue,
  type LivePolicyValue,
  type LiveRulesValue,
  type LiveTermListValue,
  type LiveVoiceModeId,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import type { ScreeningKindId } from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { inclusiveRangeOf, maxItemLengthOf, maxItemsOf, maxLengthOf } from '@/api/proto-bounds';
import type { WholeNumberRange } from '@/lib/whole-number';

export const LIVE_RANGES = {
  screenWindowSeconds: inclusiveRangeOf(LiveScreenSettingsSchema.field.windowSeconds),
  thresholdPercent: { min: 0, max: 100 },
  callsPerHour: inclusiveRangeOf(LiveUsageLimitsSchema.field.callsPerHour),
  callsPerDay: inclusiveRangeOf(LiveUsageLimitsSchema.field.callsPerDay),
  tokensPerDay: inclusiveRangeOf(LiveUsageLimitsSchema.field.tokensPerDay),
  concurrentCalls: inclusiveRangeOf(LiveUsageLimitsSchema.field.concurrentCalls),
  playerCooldownSeconds: inclusiveRangeOf(LiveUsageLimitsSchema.field.playerCooldownSeconds),
  contextLines: inclusiveRangeOf(LiveEscalationSettingsSchema.field.contextLines),
  contextSeconds: inclusiveRangeOf(LiveEscalationSettingsSchema.field.contextSeconds),
  muteMinutes: inclusiveRangeOf(LiveOutcomeRuleSchema.field.maxMinutes),
  automodTicketsPerDay: inclusiveRangeOf(LiveOutcomeSettingsSchema.field.automodTicketsPerDay),
  flaggedSharePercent: inclusiveRangeOf(LiveRaidSettingsSchema.field.flaggedSharePercent),
  flaggedFloorPlayers: inclusiveRangeOf(LiveRaidSettingsSchema.field.flaggedFloorPlayers),
  flaggedWindowSeconds: inclusiveRangeOf(LiveRaidSettingsSchema.field.flaggedWindowSeconds),
  repeatMinCharacters: inclusiveRangeOf(LiveRaidSettingsSchema.field.repeatMinCharacters),
  repeatPlayers: inclusiveRangeOf(LiveRaidSettingsSchema.field.repeatPlayers),
  repeatWindowSeconds: inclusiveRangeOf(LiveRaidSettingsSchema.field.repeatWindowSeconds),
} as const satisfies Record<string, WholeNumberRange>;

export const MAX_TERM_LISTS = maxItemsOf(LiveRulesSchema.field.termLists);
export const MAX_REGEX_RULES = maxItemsOf(LiveRulesSchema.field.regexRules);
export const MAX_TERMS = maxItemsOf(LiveTermListSchema.field.terms);
export const MAX_TERM_LENGTH = maxItemLengthOf(LiveTermListSchema.field.terms);
export const MAX_ALLOW_TERMS = maxItemsOf(LiveRulesSchema.field.allowTerms);
export const MAX_ALLOW_TERM_LENGTH = maxItemLengthOf(LiveRulesSchema.field.allowTerms);
export const MAX_PATTERN_LENGTH = maxLengthOf(LiveRegexRuleSchema.field.pattern);
export const MAX_LINK_HOSTS = maxItemsOf(LiveHeuristicsSchema.field.linkAllowlist);
export const MAX_LINK_HOST_LENGTH = maxItemLengthOf(LiveHeuristicsSchema.field.linkAllowlist);
export const MAX_TEST_LINE_LENGTH = maxLengthOf(LiveRuleTestRequestSchema.field.text);

const DIGITS_ONLY = /^\d+$/;
const RULE_ID = /^[A-Za-z0-9_-]{1,36}$/;

export function wholeNumberOf(text: string): number {
  const trimmed = text.trim();
  return DIGITS_ONLY.test(trimmed) ? Number(trimmed) : Number.NaN;
}

export function inRange(value: number, range: WholeNumberRange): boolean {
  return Number.isSafeInteger(value) && value >= range.min && value <= range.max;
}

export function clampedTo(value: number, range: WholeNumberRange): number {
  if (inRange(value, range)) return value;
  return Number.isFinite(value) && value > range.max ? range.max : range.min;
}

export function percentOf(score: number): number {
  return Math.round(score * 100);
}

export function scoreOf(percent: number): number {
  return percent / 100;
}

export function linesOf(text: string): string[] {
  return text.split('\n');
}

export function entriesOf(lines: readonly string[]): string[] {
  const seen = new Set<string>();
  const entries: string[] = [];
  for (const line of lines) {
    const entry = line.trim();
    if (entry === '' || seen.has(entry)) continue;
    seen.add(entry);
    entries.push(entry);
  }
  return entries;
}

export function nextRuleId(prefix: string, taken: readonly string[]): string {
  const used = new Set(taken);
  let index = taken.length + 1;
  while (used.has(`${prefix}-${String(index)}`)) index += 1;
  return `${prefix}-${String(index)}`;
}

export function withRule<Rule extends { id: string }>(rules: readonly Rule[], rule: Rule): Rule[] {
  return rules.some(({ id }) => id === rule.id) ? rules.map((current) => (current.id === rule.id ? rule : current)) : [...rules, rule];
}

export function withoutRule<Rule extends { id: string }>(rules: readonly Rule[], id: string): Rule[] {
  return rules.filter((rule) => rule.id !== id);
}

export type EntriesProblem = { kind: 'tooMany'; max: number } | { kind: 'tooLong'; entry: string; max: number };

function tooLongEntry(entries: readonly string[], maxLength: number): EntriesProblem | null {
  const entry = entries.find((candidate) => Array.from(candidate).length > maxLength);
  return entry === undefined ? null : { kind: 'tooLong', entry, max: maxLength };
}

function entriesProblem(lines: readonly string[], maxEntries: number, maxLength: number): EntriesProblem | null {
  const entries = entriesOf(lines);
  return entries.length > maxEntries ? { kind: 'tooMany', max: maxEntries } : tooLongEntry(entries, maxLength);
}

export function termListProblems(lists: readonly LiveTermListValue[]): (EntriesProblem | null)[] {
  const entriesOfLists = lists.map((list) => entriesOf(list.terms));
  const total = entriesOfLists.reduce((sum, entries) => sum + entries.length, 0);
  return entriesOfLists.map((entries) => {
    if (total > MAX_TERMS && entries.length > 0) return { kind: 'tooMany', max: MAX_TERMS };
    return tooLongEntry(entries, MAX_TERM_LENGTH);
  });
}

export function termListProblemOf(lists: readonly LiveTermListValue[], list: LiveTermListValue): EntriesProblem | null {
  const next = withRule(lists, list);
  return termListProblems(next)[next.findIndex(({ id }) => id === list.id)] ?? null;
}

export function allowTermsProblem(terms: readonly string[]): EntriesProblem | null {
  return entriesProblem(terms, MAX_ALLOW_TERMS, MAX_ALLOW_TERM_LENGTH);
}

export function linkAllowlistProblem(hosts: readonly string[]): EntriesProblem | null {
  return entriesProblem(hosts, MAX_LINK_HOSTS, MAX_LINK_HOST_LENGTH);
}

export type LiveHeuristicLimitsValue = Readonly<Record<LiveHeuristicId, LiveHeuristicBoundsValue>>;

function heuristicValid(heuristic: LiveHeuristicValue, bounds: LiveHeuristicBoundsValue): boolean {
  return heuristic.action === 'off'
    || ((bounds.threshold === null || inRange(heuristic.threshold, bounds.threshold))
      && (bounds.windowSeconds === null || inRange(heuristic.windowSeconds, bounds.windowSeconds)));
}

function rulesValid(rules: LiveRulesValue, limits: LiveHeuristicLimitsValue): boolean {
  return rules.termLists.length <= MAX_TERM_LISTS
    && rules.regexRules.length <= MAX_REGEX_RULES
    && rules.termLists.every((list) => RULE_ID.test(list.id))
    && termListProblems(rules.termLists).every((problem) => problem === null)
    && rules.regexRules.every((rule) => RULE_ID.test(rule.id) && rule.pattern.trim() !== '' && rule.pattern.length <= MAX_PATTERN_LENGTH)
    && allowTermsProblem(rules.allowTerms) === null
    && linkAllowlistProblem(rules.linkAllowlist) === null
    && LIVE_HEURISTIC_IDS.every((id) => heuristicValid(rules.heuristics[id], limits[id]));
}

export interface LiveDraftProblems {
  rules: boolean;
  ai: boolean;
  actions: boolean;
}

function aiValid({ escalation, screen }: LivePolicyValue): boolean {
  const { limits } = escalation;
  return inRange(screen.windowSeconds, LIVE_RANGES.screenWindowSeconds)
    && screen.thresholds.every((threshold) => inRange(percentOf(threshold.score), LIVE_RANGES.thresholdPercent))
    && inRange(limits.callsPerHour, LIVE_RANGES.callsPerHour)
    && inRange(limits.callsPerDay, LIVE_RANGES.callsPerDay)
    && inRange(limits.tokensPerDay, LIVE_RANGES.tokensPerDay)
    && inRange(limits.concurrentCalls, LIVE_RANGES.concurrentCalls)
    && inRange(limits.playerCooldownSeconds, LIVE_RANGES.playerCooldownSeconds)
    && inRange(escalation.contextLines, LIVE_RANGES.contextLines)
    && inRange(escalation.contextSeconds, LIVE_RANGES.contextSeconds);
}

function actionsValid({ outcomes, raid }: LivePolicyValue): boolean {
  return outcomes.rules.every((rule) => rule.mode !== 'act' || (rule.maxMinutes !== null && inRange(rule.maxMinutes, LIVE_RANGES.muteMinutes)))
    && inRange(outcomes.automodTicketsPerDay, LIVE_RANGES.automodTicketsPerDay)
    && (outcomes.ticketWithoutEscalation === null || inRange(percentOf(outcomes.ticketWithoutEscalation), LIVE_RANGES.thresholdPercent))
    && inRange(raid.flaggedSharePercent, LIVE_RANGES.flaggedSharePercent)
    && inRange(raid.flaggedFloorPlayers, LIVE_RANGES.flaggedFloorPlayers)
    && inRange(raid.flaggedWindowSeconds, LIVE_RANGES.flaggedWindowSeconds)
    && inRange(raid.repeatMinCharacters, LIVE_RANGES.repeatMinCharacters)
    && inRange(raid.repeatPlayers, LIVE_RANGES.repeatPlayers)
    && inRange(raid.repeatWindowSeconds, LIVE_RANGES.repeatWindowSeconds);
}

export function liveDraftProblems({ policy }: LiveModerationValue, heuristicLimits: LiveHeuristicLimitsValue): LiveDraftProblems {
  return { rules: !rulesValid(policy.rules, heuristicLimits), ai: !aiValid(policy), actions: !actionsValid(policy) };
}

export function isValidLiveDraft(value: LiveModerationValue, heuristicLimits: LiveHeuristicLimitsValue): boolean {
  return Object.values(liveDraftProblems(value, heuristicLimits)).every((problem) => problem === false);
}

export function visibleLiveValue(value: LiveModerationValue, stored: LiveModerationValue, screeningKind: ScreeningKindId): LiveModerationValue {
  const chatActive = value.dataFlow.chatMode !== 'off';
  const { escalation, outcomes, raid } = value.policy;
  return {
    ...value,
    policy: {
      ...value.policy,
      raid: chatActive ? raid : stored.policy.raid,
      escalation: escalation.enabled ? escalation : { ...stored.policy.escalation, enabled: false },
      outcomes: screeningKind === 'moderationApi'
        ? outcomes
        : { ...outcomes, ticketWithoutEscalation: stored.policy.outcomes.ticketWithoutEscalation },
    },
  };
}

export function withOutcomeRule(
  outcomes: LiveOutcomesValue,
  outcomeTarget: string,
  mode: LiveOutcomeModeId,
  maxMinutes: number,
): LiveOutcomesValue {
  const others = outcomes.rules.filter((rule) => rule.outcomeTarget !== outcomeTarget);
  return { ...outcomes, rules: canonicalOutcomeRules([...others, { outcomeTarget, mode, maxMinutes }]) };
}

export function needsVoiceAcknowledgement(chosen: LiveVoiceModeId, acknowledged: boolean, canChangeDataFlow: boolean): boolean {
  return canChangeDataFlow && chosen !== 'off' && !acknowledged;
}

export function normalizedRules(rules: LiveRulesValue): LiveRulesValue {
  return {
    ...rules,
    termLists: rules.termLists.map((list) => ({ ...list, terms: entriesOf(list.terms) })),
    regexRules: rules.regexRules.map((rule) => ({ ...rule, pattern: rule.pattern.trim() })),
    allowTerms: entriesOf(rules.allowTerms),
    linkAllowlist: entriesOf(rules.linkAllowlist),
  };
}

export function normalizedLiveValue(value: LiveModerationValue): LiveModerationValue {
  return { ...value, policy: { ...value.policy, rules: normalizedRules(value.policy.rules) } };
}
