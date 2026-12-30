import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import type { LiveRegexRuleValue, LiveRulesValue, LiveTermListValue } from '@/features/settings/moderation/live-moderation/live-moderation';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { EntriesDialog, PatternDialog, TermListDialog } from './LiveRuleDialogs';
import {
  allowTermsProblem,
  linkAllowlistProblem,
  MAX_REGEX_RULES,
  MAX_TERM_LISTS,
  nextRuleId,
  termListProblemOf,
  withoutRule,
  withRule,
} from './live-draft';
import { ACTION_LABELS, MATCH_LABELS, type LiveOutcomeTarget, type LiveRulesChange } from './live-rule-choices';

const PREVIEWED_ENTRIES = 20;

function previewOf(entries: readonly string[]): string {
  return entries.slice(0, PREVIEWED_ENTRIES).join(', ');
}

type LiveRule = LiveTermListValue | LiveRegexRuleValue;

interface RuleDialogProps<Rule> {
  title: string;
  rule: Rule;
  readOnly: boolean;
  onSave: (rule: Rule) => void;
  onClose: () => void;
}

interface RuleListProps<Rule extends LiveRule> {
  rules: Rule[];
  targets: readonly LiveOutcomeTarget[];
  max: number;
  idPrefix: string;
  labels: { title: string; add: string; edit: string; remove: string };
  column: string;
  emptyRule: Omit<Rule, 'id'>;
  removalQuestion: (rule: Rule) => string;
  titleOf: (rule: Rule) => ReactNode;
  detailOf?: (rule: Rule) => string;
  withId: (rule: Omit<Rule, 'id'>, id: string) => Rule;
  disabled: boolean;
  onChange: (update: (rules: Rule[]) => Rule[]) => void;
  renderDialog: (dialog: RuleDialogProps<Rule>) => ReactNode;
}

function RuleList<Rule extends LiveRule>({
  rules, targets, max, idPrefix, labels, column, emptyRule, removalQuestion, titleOf, detailOf, withId, disabled, onChange, renderDialog,
}: RuleListProps<Rule>) {
  const { t } = useTranslation();
  const confirmation = useConfirmation();
  const [edited, setEdited] = useState<Rule | null>(null);
  const isNew = edited !== null && !rules.some((rule) => rule.id === edited.id);
  const editTitle = isNew ? labels.add : labels.edit;
  const remove = async (rule: Rule) => {
    const confirmed = await confirmation.confirm({
      title: labels.remove,
      description: removalQuestion(rule),
      action: t('common.delete'),
      destructive: true,
    });
    if (confirmed) onChange((current) => withoutRule(current, rule.id));
  };
  return (
    <ListGroup
      title={labels.title}
      count={rules.length}
      column={column}
      actions={!disabled && (
        <IconAction variant="secondary" icon={Plus} label={labels.add} lockedReason={rules.length >= max ? t('settings.needs.limit', { max }) : undefined}
          onClick={() => { setEdited(withId(emptyRule, nextRuleId(idPrefix, rules.map((rule) => rule.id)))); }} />
      )}
    >
      <ListRows>
        {rules.map((rule) => (
          <ListRow
            key={rule.id}
            title={titleOf(rule)}
            description={[detailOf?.(rule), targets.find((target) => target.id === rule.outcomeTarget)?.name].filter((part) => part !== undefined).join(' · ')}
            onOpen={() => { setEdited(rule); }}
            column={<Badge variant="outline">{t(ACTION_LABELS[rule.action])}</Badge>}
            actions={!disabled && (
              <>
                <IconAction variant="secondary" icon={PencilSolid} label={labels.edit} onClick={() => { setEdited(rule); }} />
                <IconAction variant="secondary" icon={TrashSolid} label={labels.remove} destructive onClick={() => { void remove(rule); }} />
              </>
            )}
          />
        ))}
      </ListRows>
      {edited !== null && renderDialog({
        title: disabled ? labels.title : editTitle,
        rule: edited,
        readOnly: disabled,
        onSave: (rule) => {
          onChange((current) => withRule(current, rule));
          setEdited(null);
        },
        onClose: () => { setEdited(null); },
      })}
      {confirmation.dialog}
    </ListGroup>
  );
}

export interface LiveRulesSectionProps {
  rules: LiveRulesValue;
  targets: readonly LiveOutcomeTarget[];
  disabled: boolean;
  onChange: LiveRulesChange;
}

export function TermLists({ rules, targets, disabled, onChange }: LiveRulesSectionProps) {
  const { t } = useTranslation();
  return (
    <RuleList<LiveTermListValue>
      rules={rules.termLists}
      targets={targets}
      max={MAX_TERM_LISTS}
      idPrefix="list"
      labels={{
        title: t('settings.live.rules.termLists'),
        add: t('settings.live.rules.addList'),
        edit: t('settings.live.rules.editList'),
        remove: t('settings.live.rules.deleteList'),
      }}
      column={t('settings.live.rules.action')}
      emptyRule={{ matchMode: 'wholeWord', action: 'flag', outcomeTarget: null, terms: [] }}
      withId={(rule, id) => ({ ...rule, id })}
      removalQuestion={() => t('settings.live.rules.deleteListConfirm')}
      titleOf={(list) => <span className="line-clamp-1">{list.terms.length === 0 ? t('settings.live.rules.noTerms') : previewOf(list.terms)}</span>}
      detailOf={(list) => t(MATCH_LABELS[list.matchMode])}
      disabled={disabled}
      onChange={(update) => { onChange((current) => ({ ...current, termLists: update(current.termLists) })); }}
      renderDialog={({ rule, ...dialog }) => (
        <TermListDialog {...dialog} list={rule} targets={targets} problemOf={(list) => termListProblemOf(rules.termLists, list)} />
      )}
    />
  );
}

export function Patterns({ rules, targets, disabled, onChange }: LiveRulesSectionProps) {
  const { t } = useTranslation();
  return (
    <RuleList<LiveRegexRuleValue>
      rules={rules.regexRules}
      targets={targets}
      max={MAX_REGEX_RULES}
      idPrefix="regex"
      labels={{
        title: t('settings.live.rules.regexRules'),
        add: t('settings.live.rules.addRegex'),
        edit: t('settings.live.rules.editRegex'),
        remove: t('settings.live.rules.deleteRegex'),
      }}
      column=""
      emptyRule={{ pattern: '', action: 'flag', outcomeTarget: null }}
      withId={(rule, id) => ({ ...rule, id })}
      removalQuestion={(rule) => t('settings.live.rules.deleteRegexConfirm', { pattern: rule.pattern })}
      titleOf={(rule) => <span className="line-clamp-1 font-mono">{rule.pattern}</span>}
      disabled={disabled}
      onChange={(update) => { onChange((current) => ({ ...current, regexRules: update(current.regexRules) })); }}
      renderDialog={(dialog) => <PatternDialog {...dialog} targets={targets} />}
    />
  );
}

const EXCEPTIONS = {
  allowTerms: { title: 'settings.live.rules.allowedTerms', label: 'settings.live.rules.allowTerms', problemOf: allowTermsProblem },
  linkAllowlist: { title: 'settings.live.rules.allowedHosts', label: 'settings.live.rules.linkAllowlist', problemOf: linkAllowlistProblem },
} as const;

const EXCEPTION_KEYS = ['allowTerms', 'linkAllowlist'] as const;

export function RuleExceptions({ rules, disabled, onChange }: Omit<LiveRulesSectionProps, 'targets'>) {
  const { t } = useTranslation();
  const [edited, setEdited] = useState<keyof typeof EXCEPTIONS | null>(null);
  return (
    <ListGroup title={t('settings.live.rules.exceptions')}>
      <ListRows>
        {EXCEPTION_KEYS.map((key) => (
          <ListRow
            key={key}
            title={t(EXCEPTIONS[key].title)}
            description={previewOf(rules[key])}
            onOpen={() => { setEdited(key); }}
            actions={!disabled && <IconAction variant="secondary" icon={PencilSolid} label={t('common.edit')} onClick={() => { setEdited(key); }} />}
          />
        ))}
      </ListRows>
      {edited !== null && (
        <EntriesDialog
          title={t(EXCEPTIONS[edited].title)}
          label={t(EXCEPTIONS[edited].label)}
          entries={rules[edited]}
          readOnly={disabled}
          problemOf={EXCEPTIONS[edited].problemOf}
          onSave={(entries) => {
            onChange((current) => ({ ...current, [edited]: entries }));
            setEdited(null);
          }}
          onClose={() => { setEdited(null); }}
        />
      )}
    </ListGroup>
  );
}
