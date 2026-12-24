import {
  LIVE_HEURISTIC_IDS,
  type LiveHeuristicBoundsValue,
  type LiveHeuristicId,
  type LiveHeuristicValue,
  type LiveModerationValue,
  type LiveRulesValue,
  type LiveVoiceModeId,
} from '@/hooks/data/live-moderation';

export interface LiveRange {
  readonly min: number;
  readonly max: number;
}

export const LIVE_RANGES = {
  screenWindowSeconds: { min: 5, max: 30 },
  thresholdPercent: { min: 0, max: 100 },
  callsPerHour: { min: 1, max: 100_000 },
  callsPerDay: { min: 1, max: 1_000_000 },
  tokensPerDay: { min: 1, max: 1_000_000_000 },
  concurrentCalls: { min: 1, max: 8 },
  playerCooldownSeconds: { min: 0, max: 86_400 },
  contextLines: { min: 1, max: 100 },
  contextSeconds: { min: 10, max: 600 },
  muteMinutes: { min: 5, max: 60 },
  automodTicketsPerDay: { min: 1, max: 1_000 },
  flaggedSharePercent: { min: 1, max: 100 },
  flaggedFloorPlayers: { min: 2, max: 1_000 },
  flaggedWindowSeconds: { min: 10, max: 600 },
  repeatMinCharacters: { min: 4, max: 256 },
  repeatPlayers: { min: 2, max: 100 },
  repeatWindowSeconds: { min: 5, max: 600 },
} as const satisfies Record<string, LiveRange>;

export const MAX_TERM_LISTS = 20;
export const MAX_REGEX_RULES = 50;
export const MAX_TERMS = 1_000;
export const MAX_TERM_LENGTH = 64;
export const MAX_PATTERN_LENGTH = 256;
export const MAX_LINK_HOSTS = 200;
export const MAX_LINK_HOST_LENGTH = 253;

const DIGITS_ONLY = /^\d+$/;
const RULE_ID = /^[A-Za-z0-9_-]{1,36}$/;

export function wholeNumberOf(text: string): number {
  const trimmed = text.trim();
  return DIGITS_ONLY.test(trimmed) ? Number(trimmed) : Number.NaN;
}

export function inRange(value: number, range: LiveRange): boolean {
  return Number.isSafeInteger(value) && value >= range.min && value <= range.max;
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

function entriesFit(lines: readonly string[], maxEntries: number, maxLength: number): boolean {
  const entries = entriesOf(lines);
  return entries.length <= maxEntries && entries.every((entry) => entry.length <= maxLength);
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
    && rules.termLists.every((list) => RULE_ID.test(list.id) && entriesFit(list.terms, MAX_TERMS, MAX_TERM_LENGTH))
    && rules.regexRules.every((rule) => RULE_ID.test(rule.id) && rule.pattern.trim() !== '' && rule.pattern.length <= MAX_PATTERN_LENGTH)
    && entriesFit(rules.allowTerms, MAX_TERMS, MAX_TERM_LENGTH)
    && entriesFit(rules.linkAllowlist, MAX_LINK_HOSTS, MAX_LINK_HOST_LENGTH)
    && LIVE_HEURISTIC_IDS.every((id) => heuristicValid(rules.heuristics[id], limits[id]));
}

export function isValidLiveDraft(value: LiveModerationValue, heuristicLimits: LiveHeuristicLimitsValue): boolean {
  const { escalation, outcomes, raid, screen } = value.policy;
  const limits = escalation.limits;
  return rulesValid(value.policy.rules, heuristicLimits)
    && inRange(screen.windowSeconds, LIVE_RANGES.screenWindowSeconds)
    && screen.thresholds.every((threshold) => inRange(percentOf(threshold.score), LIVE_RANGES.thresholdPercent))
    && inRange(limits.callsPerHour, LIVE_RANGES.callsPerHour)
    && inRange(limits.callsPerDay, LIVE_RANGES.callsPerDay)
    && inRange(limits.tokensPerDay, LIVE_RANGES.tokensPerDay)
    && inRange(limits.concurrentCalls, LIVE_RANGES.concurrentCalls)
    && inRange(limits.playerCooldownSeconds, LIVE_RANGES.playerCooldownSeconds)
    && inRange(escalation.contextLines, LIVE_RANGES.contextLines)
    && inRange(escalation.contextSeconds, LIVE_RANGES.contextSeconds)
    && outcomes.rules.every((rule) => rule.mode !== 'act' || (rule.maxMinutes !== null && inRange(rule.maxMinutes, LIVE_RANGES.muteMinutes)))
    && inRange(outcomes.automodTicketsPerDay, LIVE_RANGES.automodTicketsPerDay)
    && (outcomes.ticketWithoutEscalation === null || inRange(percentOf(outcomes.ticketWithoutEscalation), LIVE_RANGES.thresholdPercent))
    && inRange(raid.flaggedSharePercent, LIVE_RANGES.flaggedSharePercent)
    && inRange(raid.flaggedFloorPlayers, LIVE_RANGES.flaggedFloorPlayers)
    && inRange(raid.flaggedWindowSeconds, LIVE_RANGES.flaggedWindowSeconds)
    && inRange(raid.repeatMinCharacters, LIVE_RANGES.repeatMinCharacters)
    && inRange(raid.repeatPlayers, LIVE_RANGES.repeatPlayers)
    && inRange(raid.repeatWindowSeconds, LIVE_RANGES.repeatWindowSeconds);
}

export function needsVoiceAcknowledgement(saved: LiveVoiceModeId, chosen: LiveVoiceModeId, acknowledged: boolean): boolean {
  return saved === 'off' && chosen !== 'off' && !acknowledged;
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
  return {
    ...value,
    policy: {
      ...value.policy,
      rules: normalizedRules(value.policy.rules),
      outcomes: {
        ...value.policy.outcomes,
        rules: value.policy.outcomes.rules.map((rule) => (rule.mode === 'act' ? rule : { ...rule, maxMinutes: null })),
      },
    },
  };
}
