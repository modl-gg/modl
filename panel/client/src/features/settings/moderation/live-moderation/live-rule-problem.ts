import type { TFunction } from 'i18next';
import type { LiveHeuristicId } from '@/features/settings/moderation/live-moderation/live-moderation';
import { apiErrorCode, apiFieldViolations } from '@/api/http-error';

export const HEURISTIC_LABELS: Record<LiveHeuristicId, string> = {
  messageRate: 'settings.live.rules.heuristicMessageRate',
  repetition: 'settings.live.rules.heuristicRepetition',
  similarity: 'settings.live.rules.heuristicSimilarity',
  caps: 'settings.live.rules.heuristicCaps',
  links: 'settings.live.rules.heuristicLinks',
  ipAddresses: 'settings.live.rules.heuristicIpAddresses',
  newAccounts: 'settings.live.rules.heuristicNewAccounts',
};

type LiveRuleSectionId = 'termLists' | 'regexRules' | 'heuristics';

interface LiveRuleProblem {
  section: LiveRuleSectionId;
  row: number | null;
  heuristic: LiveHeuristicId | null;
  problem: string;
}

const RULE_INVALID = 'LIVE_RULE_INVALID';

const RULE_FIELD = /^rules\.(term_lists|allow_terms|regex_rules|heuristics)(?:\[(\d+)\]|\.(\w+))?/;

const RULE_SECTIONS: Readonly<Record<string, LiveRuleSectionId>> = {
  term_lists: 'termLists',
  allow_terms: 'termLists',
  regex_rules: 'regexRules',
  heuristics: 'heuristics',
};

const HEURISTIC_FIELDS: Readonly<Record<string, LiveHeuristicId>> = {
  message_rate: 'messageRate',
  repetition: 'repetition',
  similarity: 'similarity',
  caps: 'caps',
  links: 'links',
  ip_addresses: 'ipAddresses',
  new_accounts: 'newAccounts',
};

export function liveRuleProblem(error: unknown): LiveRuleProblem | null {
  const violation = apiErrorCode(error) === RULE_INVALID ? apiFieldViolations(error)[0] : undefined;
  if (violation === undefined) return null;
  const [, field = '', index, heuristic = ''] = RULE_FIELD.exec(violation.field) ?? [];
  const section = RULE_SECTIONS[field];
  if (section === undefined) return null;
  return {
    section,
    row: index === undefined || field === 'allow_terms' ? null : Number(index) + 1,
    heuristic: HEURISTIC_FIELDS[heuristic] ?? null,
    problem: violation.message,
  };
}

const SECTION_LABELS: Record<LiveRuleSectionId, string> = {
  termLists: 'settings.live.rules.termLists',
  regexRules: 'settings.live.rules.regexRules',
  heuristics: 'settings.live.rules.heuristics',
};

export function liveRuleProblemText(error: unknown, t: TFunction): string | null {
  const found = liveRuleProblem(error);
  if (found === null) return null;
  const label = t(found.heuristic === null ? SECTION_LABELS[found.section] : HEURISTIC_LABELS[found.heuristic]);
  const rule = found.row === null ? label : `${label} ${String(found.row)}`;
  return `${rule}: ${found.problem}`;
}
