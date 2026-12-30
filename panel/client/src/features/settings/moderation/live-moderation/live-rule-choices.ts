import { useTranslation } from 'react-i18next';
import {
  LIVE_MATCH_MODES,
  LIVE_RULE_ACTIONS,
  type LiveMatchModeId,
  type LiveRuleActionId,
  type LiveRulesValue,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import type { LiveChoice } from './LiveFields';
import type { EntriesProblem } from './live-draft';

const NO_TARGET = 'none';

export type LiveRulesChange = (update: (rules: LiveRulesValue) => LiveRulesValue) => void;

export interface LiveOutcomeTarget {
  id: string;
  name: string;
}

export const ACTION_LABELS: Record<LiveRuleActionId, string> = {
  off: 'settings.live.rules.actionOff',
  flag: 'settings.live.rules.actionFlag',
  warn: 'settings.live.rules.actionWarn',
  block: 'settings.live.rules.actionBlock',
};

export const MATCH_LABELS: Record<LiveMatchModeId, string> = {
  wholeWord: 'settings.live.rules.matchWholeWord',
  anywhere: 'settings.live.rules.matchAnywhere',
  prefix: 'settings.live.rules.matchPrefix',
  suffix: 'settings.live.rules.matchSuffix',
};

export function useMatchChoices(): LiveChoice<LiveMatchModeId>[] {
  const { t } = useTranslation();
  return LIVE_MATCH_MODES.map((mode) => ({ value: mode, label: t(MATCH_LABELS[mode]) }));
}

export function useActionChoices(): LiveChoice<LiveRuleActionId>[] {
  const { t } = useTranslation();
  return LIVE_RULE_ACTIONS.map((action) => ({ value: action, label: t(ACTION_LABELS[action]) }));
}

export function useTargetChoices(targets: readonly LiveOutcomeTarget[]): LiveChoice<string>[] {
  const { t } = useTranslation();
  return [{ value: NO_TARGET, label: t('settings.live.rules.noOutcome') }, ...targets.map(({ id, name }) => ({ value: id, label: name }))];
}

export function targetChoiceOf(target: string | null): string {
  return target ?? NO_TARGET;
}

export function targetOfChoice(choice: string): string | null {
  return choice === NO_TARGET ? null : choice;
}

export function useEntriesProblemText(): (problem: EntriesProblem | null) => string | null {
  const { t } = useTranslation();
  return (problem) => {
    if (problem === null) return null;
    return problem.kind === 'tooMany'
      ? t('settings.live.rules.tooManyEntries', { max: problem.max })
      : t('settings.live.rules.entryTooLong', { entry: problem.entry, max: problem.max });
  };
}
