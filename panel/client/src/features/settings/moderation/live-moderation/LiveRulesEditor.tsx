import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { useCheckOutcome } from '@/features/settings/save/use-check-outcome';
import {
  LIVE_HEURISTIC_IDS,
  LIVE_MATCH_MODES,
  LIVE_RULE_ACTIONS,
  useTestLiveRules,
  type LiveBoundsValue,
  type LiveHeuristicBoundsValue,
  type LiveHeuristicId,
  type LiveHeuristicValue,
  type LiveMatchModeId,
  type LiveRegexRuleValue,
  type LiveRuleActionId,
  type LiveRuleTestResult,
  type LiveRulesValue,
  type LiveTermListValue,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { describeError } from '@/api/http-error';
import { FIELD_WIDTH, SettingsSection } from '../../layout/SettingsSections';
import { LiveLines, LiveNumber, LiveSelect, type LiveChoice } from './LiveFields';
import {
  MAX_PATTERN_LENGTH,
  MAX_REGEX_RULES,
  MAX_TERM_LISTS,
  MAX_TEST_LINE_LENGTH,
  allowTermsProblem,
  inRange,
  linkAllowlistProblem,
  nextRuleId,
  normalizedRules,
  termListProblems,
  type EntriesProblem,
  type LiveHeuristicLimitsValue,
} from './live-draft';
import { HEURISTIC_LABELS, liveRuleProblemText } from './live-rule-problem';

export const NO_TARGET = 'none';

export interface LiveOutcomeTarget {
  id: string;
  name: string;
}

const ACTION_LABELS: Record<LiveRuleActionId, string> = {
  off: 'settings.live.rules.actionOff',
  flag: 'settings.live.rules.actionFlag',
  warn: 'settings.live.rules.actionWarn',
  block: 'settings.live.rules.actionBlock',
};

const MATCH_LABELS: Record<LiveMatchModeId, string> = {
  wholeWord: 'settings.live.rules.matchWholeWord',
  anywhere: 'settings.live.rules.matchAnywhere',
  prefix: 'settings.live.rules.matchPrefix',
  suffix: 'settings.live.rules.matchSuffix',
};

interface ThresholdLabel {
  label: string;
  unit: string | null;
}

const THRESHOLD_LABELS: Record<LiveHeuristicId, ThresholdLabel> = {
  messageRate: { label: 'settings.live.rules.thresholdMessages', unit: null },
  repetition: { label: 'settings.live.rules.thresholdRepeats', unit: null },
  similarity: { label: 'settings.live.rules.thresholdRepeats', unit: null },
  caps: { label: 'settings.live.rules.thresholdCaps', unit: 'settings.live.percent' },
  links: { label: 'settings.live.rules.threshold', unit: null },
  ipAddresses: { label: 'settings.live.rules.threshold', unit: null },
  newAccounts: { label: 'settings.live.rules.thresholdAccountAge', unit: 'settings.live.hours' },
};

function clamped(value: number, bounds: LiveBoundsValue | null): number {
  if (bounds === null || inRange(value, bounds)) return value;
  return Number.isFinite(value) && value > bounds.max ? bounds.max : bounds.min;
}

interface LiveRulesEditorProps {
  rules: LiveRulesValue;
  limits: LiveHeuristicLimitsValue;
  targets: readonly LiveOutcomeTarget[];
  disabled: boolean;
  onChange: (rules: LiveRulesValue) => void;
}

function useEntriesProblemText(): (problem: EntriesProblem | null | undefined) => string | null {
  const { t } = useTranslation();
  return (problem) => {
    if (problem === null || problem === undefined) return null;
    return problem.kind === 'tooMany'
      ? t('settings.live.rules.tooManyEntries', { max: problem.max })
      : t('settings.live.rules.entryTooLong', { entry: problem.entry, max: problem.max });
  };
}

function useActionChoices(): LiveChoice<LiveRuleActionId>[] {
  const { t } = useTranslation();
  return LIVE_RULE_ACTIONS.map((action) => ({ value: action, label: t(ACTION_LABELS[action]) }));
}

function useTargetChoices(targets: readonly LiveOutcomeTarget[]): LiveChoice<string>[] {
  const { t } = useTranslation();
  return [{ value: NO_TARGET, label: t('settings.live.rules.noOutcome') }, ...targets.map((target) => ({ value: target.id, label: target.name }))];
}

function targetOf(choice: string): string | null {
  return choice === NO_TARGET ? null : choice;
}

interface TermListRowProps {
  list: LiveTermListValue;
  error: string | null;
  targets: readonly LiveOutcomeTarget[];
  disabled: boolean;
  onChange: (list: LiveTermListValue) => void;
  onRemove: () => void;
}

function TermListRow({ list, error, targets, disabled, onChange, onRemove }: TermListRowProps) {
  const { t } = useTranslation();
  const actions = useActionChoices();
  const targetChoices = useTargetChoices(targets);
  return (
    <li className="space-y-4 py-4">
      <div className="flex flex-wrap items-end gap-4">
        <LiveSelect
          label={t('settings.live.rules.match')}
          value={list.matchMode}
          choices={LIVE_MATCH_MODES.map((mode) => ({ value: mode, label: t(MATCH_LABELS[mode]) }))}
          disabled={disabled}
          onChange={(matchMode) => { onChange({ ...list, matchMode }); }}
        />
        <LiveSelect label={t('settings.live.rules.action')} value={list.action} choices={actions} disabled={disabled}
          onChange={(action) => { onChange({ ...list, action }); }} />
        <LiveSelect label={t('settings.live.rules.outcome')} value={list.outcomeTarget ?? NO_TARGET} choices={targetChoices} disabled={disabled}
          onChange={(choice) => { onChange({ ...list, outcomeTarget: targetOf(choice) }); }} />
        <Button type="button" variant="ghost" size="sm" disabled={disabled} onClick={onRemove}>{t('common.remove')}</Button>
      </div>
      <LiveLines label={t('settings.live.rules.terms')} lines={list.terms} disabled={disabled} error={error}
        onChange={(terms) => { onChange({ ...list, terms }); }} />
    </li>
  );
}

interface RegexRowProps {
  rule: LiveRegexRuleValue;
  targets: readonly LiveOutcomeTarget[];
  disabled: boolean;
  onChange: (rule: LiveRegexRuleValue) => void;
  onRemove: () => void;
}

function RegexRow({ rule, targets, disabled, onChange, onRemove }: RegexRowProps) {
  const { t } = useTranslation();
  const actions = useActionChoices();
  const targetChoices = useTargetChoices(targets);
  return (
    <li className="flex flex-wrap items-end gap-4 py-4">
      <Field label={t('settings.live.rules.pattern')} error={rule.pattern.trim() === '' ? t('settings.live.rules.patternRequired') : null}>
        {(control) => (
          <Input
            {...control}
            value={rule.pattern}
            maxLength={MAX_PATTERN_LENGTH}
            disabled={disabled}
            spellCheck={false}
            className={`${FIELD_WIDTH.short} font-mono text-xs`}
            onChange={(event) => { onChange({ ...rule, pattern: event.target.value }); }}
          />
        )}
      </Field>
      <LiveSelect label={t('settings.live.rules.action')} value={rule.action} choices={actions} disabled={disabled}
        onChange={(action) => { onChange({ ...rule, action }); }} />
      <LiveSelect label={t('settings.live.rules.outcome')} value={rule.outcomeTarget ?? NO_TARGET} choices={targetChoices} disabled={disabled}
        onChange={(choice) => { onChange({ ...rule, outcomeTarget: targetOf(choice) }); }} />
      <Button type="button" variant="ghost" size="sm" disabled={disabled} onClick={onRemove}>{t('common.remove')}</Button>
    </li>
  );
}

function RuleTester({ rules }: { rules: LiveRulesValue }) {
  const { t } = useTranslation();
  const [text, setText] = useState('');
  const test = useTestLiveRules();
  const request = { text, rules: normalizedRules(rules) };
  const { outcome, run } = useCheckOutcome<LiveRuleTestResult>(JSON.stringify([request.text, request.rules]));
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end gap-3">
        <Field label={t('settings.live.rules.testLine')}>
          {(control) => (
            <Input {...control} value={text} maxLength={MAX_TEST_LINE_LENGTH} className={FIELD_WIDTH.text}
              onChange={(event) => { setText(event.target.value); }} />
          )}
        </Field>
        <Button type="button" variant="secondary" size="sm" disabled={text.trim() === '' || test.isPending}
          onClick={() => { void run(async () => test.mutateAsync(request)); }}>
          {t('settings.live.rules.test')}
        </Button>
      </div>
      {outcome?.kind === 'error' && (
        <Notice variant="error" announce>
          {liveRuleProblemText(outcome.error, t) ?? describeError(outcome.error, t('settings.live.rules.testFailed'))}
        </Notice>
      )}
      {outcome?.kind === 'result' && (
        <div className="space-y-1 text-sm" aria-live="polite">
          <p>{t(ACTION_LABELS[outcome.result.action])}</p>
          {outcome.result.hits.map((hit) => (
            <p key={`${hit.kind ?? ''}-${hit.ruleId}`} className="font-mono text-xs text-muted-foreground">
              {t('settings.live.rules.hit', { rule: hit.ruleId, action: t(ACTION_LABELS[hit.action]) })}
            </p>
          ))}
        </div>
      )}
    </div>
  );
}

interface HeuristicRowProps {
  id: LiveHeuristicId;
  heuristic: LiveHeuristicValue;
  bounds: LiveHeuristicBoundsValue;
  disabled: boolean;
  onChange: (heuristic: LiveHeuristicValue) => void;
}

function HeuristicRow({ id, heuristic, bounds, disabled, onChange }: HeuristicRowProps) {
  const { t } = useTranslation();
  const actions = useActionChoices();
  const threshold = THRESHOLD_LABELS[id];
  const choose = (action: LiveRuleActionId) => {
    onChange({
      action,
      threshold: clamped(heuristic.threshold, bounds.threshold),
      windowSeconds: clamped(heuristic.windowSeconds, bounds.windowSeconds),
    });
  };
  return (
    <li className="flex flex-wrap items-end gap-4 py-4">
      <LiveSelect label={t(HEURISTIC_LABELS[id])} value={heuristic.action} choices={actions} disabled={disabled} onChange={choose} />
      {heuristic.action !== 'off' && bounds.threshold !== null && (
        <LiveNumber label={t(threshold.label)} unit={threshold.unit === null ? undefined : t(threshold.unit)} value={heuristic.threshold}
          range={bounds.threshold} disabled={disabled} onChange={(next) => { onChange({ ...heuristic, threshold: next }); }} />
      )}
      {heuristic.action !== 'off' && bounds.windowSeconds !== null && (
        <LiveNumber label={t('settings.live.rules.window')} unit={t('settings.live.seconds')} value={heuristic.windowSeconds}
          range={bounds.windowSeconds} disabled={disabled} onChange={(windowSeconds) => { onChange({ ...heuristic, windowSeconds }); }} />
      )}
    </li>
  );
}

export function LiveRulesEditor({ rules, limits, targets, disabled, onChange }: LiveRulesEditorProps) {
  const { t } = useTranslation();
  const problemText = useEntriesProblemText();
  const termProblems = termListProblems(rules.termLists);
  const replaceList = (index: number, list: LiveTermListValue) => {
    onChange({ ...rules, termLists: rules.termLists.map((current, at) => (at === index ? list : current)) });
  };
  const replaceRegex = (index: number, rule: LiveRegexRuleValue) => {
    onChange({ ...rules, regexRules: rules.regexRules.map((current, at) => (at === index ? rule : current)) });
  };
  const addList = () => {
    const id = nextRuleId('list', rules.termLists.map((list) => list.id));
    onChange({ ...rules, termLists: [...rules.termLists, { id, matchMode: 'wholeWord', action: 'flag', outcomeTarget: null, terms: [] }] });
  };
  const addRegex = () => {
    const id = nextRuleId('regex', rules.regexRules.map((rule) => rule.id));
    onChange({ ...rules, regexRules: [...rules.regexRules, { id, pattern: '', action: 'flag', outcomeTarget: null }] });
  };

  return (
    <>
      <SettingsSection
        title={t('settings.live.rules.termLists')}
        action={(
          <Button type="button" variant="secondary" size="sm" disabled={disabled || rules.termLists.length >= MAX_TERM_LISTS} onClick={addList}>
            {t('settings.live.rules.addList')}
          </Button>
        )}
      >
        {rules.termLists.length > 0 && (
          <ul className="divide-y">
            {rules.termLists.map((list, index) => (
              <TermListRow
                key={list.id}
                list={list}
                error={problemText(termProblems[index])}
                targets={targets}
                disabled={disabled}
                onChange={(next) => { replaceList(index, next); }}
                onRemove={() => { onChange({ ...rules, termLists: rules.termLists.filter((_, at) => at !== index) }); }}
              />
            ))}
          </ul>
        )}
        <LiveLines label={t('settings.live.rules.allowTerms')} lines={rules.allowTerms} disabled={disabled} error={problemText(allowTermsProblem(rules))}
          onChange={(allowTerms) => { onChange({ ...rules, allowTerms }); }} />
      </SettingsSection>

      <SettingsSection
        title={t('settings.live.rules.regexRules')}
        action={(
          <Button type="button" variant="secondary" size="sm" disabled={disabled || rules.regexRules.length >= MAX_REGEX_RULES} onClick={addRegex}>
            {t('settings.live.rules.addRegex')}
          </Button>
        )}
      >
        {rules.regexRules.length > 0 && (
          <ul className="divide-y">
            {rules.regexRules.map((rule, index) => (
              <RegexRow
                key={rule.id}
                rule={rule}
                targets={targets}
                disabled={disabled}
                onChange={(next) => { replaceRegex(index, next); }}
                onRemove={() => { onChange({ ...rules, regexRules: rules.regexRules.filter((_, at) => at !== index) }); }}
              />
            ))}
          </ul>
        )}
      </SettingsSection>

      <SettingsSection title={t('settings.live.rules.heuristics')}>
        <ul className="divide-y">
          {LIVE_HEURISTIC_IDS.map((id) => (
            <HeuristicRow key={id} id={id} heuristic={rules.heuristics[id]} bounds={limits[id]} disabled={disabled}
              onChange={(heuristic) => { onChange({ ...rules, heuristics: { ...rules.heuristics, [id]: heuristic } }); }} />
          ))}
        </ul>
        <LiveLines label={t('settings.live.rules.linkAllowlist')} lines={rules.linkAllowlist} disabled={disabled} error={problemText(linkAllowlistProblem(rules))}
          onChange={(linkAllowlist) => { onChange({ ...rules, linkAllowlist }); }} />
      </SettingsSection>

      <SettingsSection title={t('settings.live.rules.testTitle')}>
        <RuleTester rules={rules} />
      </SettingsSection>
    </>
  );
}
