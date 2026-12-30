import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import type { LiveRegexRuleValue, LiveTermListValue } from '@/features/settings/moderation/live-moderation/live-moderation';
import { SettingsEditorDialog } from '../../layout/SettingsEditorDialog';
import { LiveLines, LiveSelect } from './LiveFields';
import { entriesOf, MAX_PATTERN_LENGTH, type EntriesProblem } from './live-draft';
import {
  targetChoiceOf,
  targetOfChoice,
  useActionChoices,
  useEntriesProblemText,
  useMatchChoices,
  useTargetChoices,
  type LiveOutcomeTarget,
} from './live-rule-choices';

interface TermListDialogProps {
  title: string;
  list: LiveTermListValue;
  targets: readonly LiveOutcomeTarget[];
  problemOf: (list: LiveTermListValue) => EntriesProblem | null;
  onSave: (list: LiveTermListValue) => void;
  readOnly: boolean;
  onClose: () => void;
}

export function TermListDialog({ title, list, targets, problemOf, readOnly, onSave, onClose }: TermListDialogProps) {
  const { t } = useTranslation();
  const problemText = useEntriesProblemText();
  const matches = useMatchChoices();
  const actions = useActionChoices();
  const outcomes = useTargetChoices(targets);
  const [draft, setDraft] = useState(list);
  const problem = problemOf(draft);
  return (
    <SettingsEditorDialog readOnly={readOnly} title={title} complete={problem === null && entriesOf(draft.terms).length > 0} onClose={onClose}
      onSave={() => { onSave({ ...draft, terms: entriesOf(draft.terms) }); }}>
      <LiveLines label={t('settings.live.rules.terms')} lines={draft.terms} error={problemText(problem)}
        onChange={(terms) => { setDraft((current) => ({ ...current, terms })); }} />
      <div className="grid gap-4 sm:grid-cols-3">
        <LiveSelect label={t('settings.live.rules.match')} value={draft.matchMode} choices={matches} disabled={readOnly}
          onChange={(matchMode) => { setDraft((current) => ({ ...current, matchMode })); }} />
        <LiveSelect label={t('settings.live.rules.action')} value={draft.action} choices={actions} disabled={readOnly}
          onChange={(action) => { setDraft((current) => ({ ...current, action })); }} />
        <LiveSelect label={t('settings.live.rules.outcome')} value={targetChoiceOf(draft.outcomeTarget)} choices={outcomes} disabled={readOnly}
          onChange={(choice) => { setDraft((current) => ({ ...current, outcomeTarget: targetOfChoice(choice) })); }} />
      </div>
    </SettingsEditorDialog>
  );
}

interface PatternDialogProps {
  title: string;
  rule: LiveRegexRuleValue;
  targets: readonly LiveOutcomeTarget[];
  onSave: (rule: LiveRegexRuleValue) => void;
  readOnly: boolean;
  onClose: () => void;
}

export function PatternDialog({ title, rule, targets, readOnly, onSave, onClose }: PatternDialogProps) {
  const { t } = useTranslation();
  const actions = useActionChoices();
  const outcomes = useTargetChoices(targets);
  const [draft, setDraft] = useState(rule);
  const pattern = draft.pattern.trim();
  return (
    <SettingsEditorDialog readOnly={readOnly} title={title} complete={pattern !== ''} onClose={onClose} onSave={() => { onSave({ ...draft, pattern }); }}>
      <Field label={t('settings.live.rules.pattern')}>
        {(control) => (
          <Input {...control} value={draft.pattern} maxLength={MAX_PATTERN_LENGTH} spellCheck={false} className="font-mono text-xs"
            onChange={(event) => { const next = event.target.value; setDraft((current) => ({ ...current, pattern: next })); }} />
        )}
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <LiveSelect label={t('settings.live.rules.action')} value={draft.action} choices={actions} disabled={readOnly}
          onChange={(action) => { setDraft((current) => ({ ...current, action })); }} />
        <LiveSelect label={t('settings.live.rules.outcome')} value={targetChoiceOf(draft.outcomeTarget)} choices={outcomes} disabled={readOnly}
          onChange={(choice) => { setDraft((current) => ({ ...current, outcomeTarget: targetOfChoice(choice) })); }} />
      </div>
    </SettingsEditorDialog>
  );
}

interface EntriesDialogProps {
  title: string;
  label: string;
  entries: string[];
  problemOf: (entries: string[]) => EntriesProblem | null;
  onSave: (entries: string[]) => void;
  readOnly: boolean;
  onClose: () => void;
}

export function EntriesDialog({ title, label, entries, problemOf, readOnly, onSave, onClose }: EntriesDialogProps) {
  const problemText = useEntriesProblemText();
  const [draft, setDraft] = useState(entries);
  const problem = problemOf(draft);
  return (
    <SettingsEditorDialog readOnly={readOnly} title={title} complete={problem === null} onClose={onClose} onSave={() => { onSave(entriesOf(draft)); }}>
      <LiveLines label={label} lines={draft} error={problemText(problem)} onChange={setDraft} />
    </SettingsEditorDialog>
  );
}
