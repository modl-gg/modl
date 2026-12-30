import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { useCheckOutcome } from '@/features/settings/save/use-check-outcome';
import {
  useTestLiveRules,
  type LiveRuleTestResult,
  type LiveRulesValue,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { describeError } from '@/api/http-error';
import { FIELD_WIDTH, SettingsSection } from '../../layout/SettingsSections';
import { Patterns, RuleExceptions, TermLists, type LiveRulesSectionProps } from './LiveRuleLists';
import { SpamCheckTable } from './LiveTables';
import { MAX_TEST_LINE_LENGTH, normalizedRules, type LiveHeuristicLimitsValue } from './live-draft';
import { ACTION_LABELS } from './live-rule-choices';
import { liveRuleProblemText } from './live-rule-problem';

function RuleTester({ rules, disabled }: { rules: LiveRulesValue; disabled: boolean }) {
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
            <Input {...control} value={text} maxLength={MAX_TEST_LINE_LENGTH} disabled={disabled} className={FIELD_WIDTH.text}
              onChange={(event) => { setText(event.target.value); }} />
          )}
        </Field>
        <Button type="button" variant="secondary" disabled={disabled || text.trim() === '' || test.isPending}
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
          <p>{t(outcome.result.action === 'off' ? 'settings.live.rules.noHit' : ACTION_LABELS[outcome.result.action])}</p>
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

interface LiveRulesEditorProps extends LiveRulesSectionProps {
  limits: LiveHeuristicLimitsValue;
}

export function LiveRulesEditor({ rules, limits, targets, disabled, onChange }: LiveRulesEditorProps) {
  const { t } = useTranslation();
  return (
    <div className="space-y-9">
      <TermLists rules={rules} targets={targets} disabled={disabled} onChange={onChange} />
      <Patterns rules={rules} targets={targets} disabled={disabled} onChange={onChange} />
      <RuleExceptions rules={rules} disabled={disabled} onChange={onChange} />
      <SpamCheckTable rules={rules} limits={limits} disabled={disabled} onChange={onChange} />
      <SettingsSection title={t('settings.live.rules.testTitle')}>
        <RuleTester rules={rules} disabled={disabled} />
      </SettingsSection>
    </div>
  );
}
