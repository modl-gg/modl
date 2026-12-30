import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { EditableCell, NumberCellInput, SelectCellTrigger } from '@/components/ui/EditableCell';
import {
  LIVE_HEURISTIC_IDS,
  type LiveBoundsValue,
  type LiveHeuristicId,
  type LiveHeuristicValue,
  type LiveOutcomeDefaultsValue,
  type LiveOutcomeModeId,
  type LiveOutcomeStatsValue,
  type LiveOutcomesValue,
  type LiveRuleActionId,
  type LiveRulesValue,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import type { WholeNumberRange } from '@/lib/whole-number';
import { SettingsTable } from '../../layout/SettingsTable';
import { LiveChoices } from './LiveFields';
import { clampedTo, inRange, LIVE_RANGES, wholeNumberOf, withOutcomeRule, type LiveHeuristicLimitsValue } from './live-draft';
import { useActionChoices, type LiveOutcomeTarget, type LiveRulesChange } from './live-rule-choices';
import { HEURISTIC_LABELS } from './live-rule-problem';

type CellUnit = 'percent' | 'second' | 'minute' | 'hour';

const THRESHOLD_UNITS: Record<LiveHeuristicId, CellUnit | null> = {
  messageRate: null,
  repetition: null,
  similarity: null,
  caps: 'percent',
  links: null,
  ipAddresses: null,
  newAccounts: 'hour',
};

const OUTCOME_LABELS: Record<LiveOutcomeModeId, string> = {
  flag: 'settings.live.outcomes.flag',
  act: 'settings.live.outcomes.act',
};
const OUTCOME_MODES: readonly LiveOutcomeModeId[] = ['flag', 'act'];

interface NumberCellProps {
  labelledBy: string;
  unit: CellUnit | null;
  range: WholeNumberRange;
  value: number;
  disabled: boolean;
  onChange: (value: number) => void;
}

function NumberCell({ labelledBy, unit, range, value, disabled, onChange }: NumberCellProps) {
  const { i18n } = useTranslation();
  const [typed, setTyped] = useState<string | null>(null);
  const format = new Intl.NumberFormat(i18n.language, unit === null ? {} : { style: 'unit', unit, unitDisplay: unit === 'percent' ? 'short' : 'long' });
  const close = (cancelled: boolean) => {
    const entered = typed === null || cancelled ? Number.NaN : wholeNumberOf(typed);
    if (!Number.isNaN(entered)) onChange(clampedTo(entered, range));
    setTyped(null);
  };
  return (
    <EditableCell labelledBy={labelledBy} text={format.format(value)} disabled={disabled} onClose={close}>
      <NumberCellInput
        labelledBy={labelledBy}
        range={range}
        value={typed ?? String(value)}
        invalid={typed !== null && !inRange(wholeNumberOf(typed), range)}
        className="w-20"
        onChange={setTyped}
      />
    </EditableCell>
  );
}

function clampedWithin(value: number, bounds: LiveBoundsValue | null): number {
  return bounds === null ? value : clampedTo(value, bounds);
}

interface SpamCheckTableProps {
  rules: LiveRulesValue;
  limits: LiveHeuristicLimitsValue;
  disabled: boolean;
  onChange: LiveRulesChange;
}

export function SpamCheckTable({ rules, limits, disabled, onChange }: SpamCheckTableProps) {
  const { t } = useTranslation();
  const tableId = useId();
  const actions = useActionChoices();
  const change = (id: LiveHeuristicId, heuristic: LiveHeuristicValue) => {
    onChange((current) => ({ ...current, heuristics: { ...current.heuristics, [id]: heuristic } }));
  };
  const choose = (id: LiveHeuristicId, action: LiveRuleActionId) => {
    const { threshold, windowSeconds } = rules.heuristics[id];
    change(id, {
      action,
      threshold: clampedWithin(threshold, limits[id].threshold),
      windowSeconds: clampedWithin(windowSeconds, limits[id].windowSeconds),
    });
  };
  return (
    <SettingsTable
      className="min-w-xl"
      head={(
        <>
          <th scope="col" className="w-2/5">{t('settings.live.rules.heuristics')}</th>
          <th id={`${tableId}-action`} scope="col">{t('settings.live.rules.action')}</th>
          <th id={`${tableId}-limit`} scope="col">{t('settings.live.rules.threshold')}</th>
          <th id={`${tableId}-window`} scope="col">{t('settings.live.rules.window')}</th>
        </>
      )}
    >
      {LIVE_HEURISTIC_IDS.map((id) => {
        const heuristic = rules.heuristics[id];
        const bounds = limits[id];
        const rowId = `${tableId}-${id}`;
        const active = heuristic.action !== 'off';
        return (
          <tr key={id}>
            <th id={rowId} scope="row" className="text-left font-medium">{t(HEURISTIC_LABELS[id])}</th>
            <td>
              <LiveChoices value={heuristic.action} choices={actions} disabled={disabled} onChange={(action) => { choose(id, action); }}>
                <SelectCellTrigger labelledBy={`${rowId} ${tableId}-action`} />
              </LiveChoices>
            </td>
            <td>
              {active && bounds.threshold !== null && (
                <NumberCell labelledBy={`${rowId} ${tableId}-limit`} unit={THRESHOLD_UNITS[id]} range={bounds.threshold} value={heuristic.threshold}
                  disabled={disabled} onChange={(threshold) => { change(id, { ...heuristic, threshold }); }} />
              )}
            </td>
            <td>
              {active && bounds.windowSeconds !== null && (
                <NumberCell labelledBy={`${rowId} ${tableId}-window`} unit="second" range={bounds.windowSeconds} value={heuristic.windowSeconds}
                  disabled={disabled} onChange={(windowSeconds) => { change(id, { ...heuristic, windowSeconds }); }} />
              )}
            </td>
          </tr>
        );
      })}
    </SettingsTable>
  );
}

function StaffAgreement({ stats }: { stats: LiveOutcomeStatsValue }) {
  const { t } = useTranslation();
  return (
    <>
      {stats.decided > 0 && <p className="tabular-nums">{t('settings.live.outcomes.agreement', { agreed: stats.agreed, decided: stats.decided })}</p>}
      {stats.pendingFlags > 0 && (
        <p className="text-label tabular-nums text-muted-foreground">{t('settings.live.outcomes.notTicketed', { count: stats.pendingFlags })}</p>
      )}
    </>
  );
}

interface OutcomeTableProps {
  outcomes: LiveOutcomesValue;
  targets: readonly LiveOutcomeTarget[];
  stats: readonly LiveOutcomeStatsValue[];
  defaults: LiveOutcomeDefaultsValue;
  disabled: boolean;
  onChange: (outcomes: LiveOutcomesValue) => void;
}

export function OutcomeTable({ outcomes, targets, stats, defaults, disabled, onChange }: OutcomeTableProps) {
  const { t } = useTranslation();
  const tableId = useId();
  if (targets.length === 0) return null;
  return (
    <SettingsTable
      className="min-w-xl"
      head={(
        <>
          <th scope="col" className="w-[30%]">{t('settings.live.outcomes.title')}</th>
          <th id={`${tableId}-action`} scope="col" className="w-1/5">{t('settings.live.rules.action')}</th>
          <th id={`${tableId}-length`} scope="col" className="w-1/5">{t('settings.live.outcomes.muteMinutes')}</th>
          <th scope="col">{t('settings.live.outcomes.staffAgreed')}</th>
        </>
      )}
    >
      {targets.map((target) => {
        const rule = outcomes.rules.find((candidate) => candidate.outcomeTarget === target.id);
        const targetStats = stats.find((entry) => entry.outcomeTarget === target.id);
        const mode = rule?.mode ?? 'flag';
        const actAllowed = mode === 'act' || targetStats?.ready === true;
        const rowId = `${tableId}-${target.id}`;
        return (
          <tr key={target.id}>
            <th id={rowId} scope="row" className="text-left font-medium wrap-anywhere">{target.name}</th>
            <td>
              <LiveChoices
                value={mode}
                choices={OUTCOME_MODES.map((option) => ({ value: option, label: t(OUTCOME_LABELS[option]), unavailable: option === 'act' && !actAllowed }))}
                disabled={disabled}
                onChange={(next) => { onChange(withOutcomeRule(outcomes, target.id, next, rule?.maxMinutes ?? defaults.muteMinutes)); }}
              >
                <SelectCellTrigger labelledBy={`${rowId} ${tableId}-action`} />
              </LiveChoices>
            </td>
            <td>
              {rule?.mode === 'act' && (
                <NumberCell labelledBy={`${rowId} ${tableId}-length`} unit="minute" range={LIVE_RANGES.muteMinutes} value={rule.maxMinutes ?? defaults.muteMinutes}
                  disabled={disabled} onChange={(minutes) => { onChange(withOutcomeRule(outcomes, target.id, 'act', minutes)); }} />
              )}
            </td>
            <td className="py-1">{targetStats !== undefined && <StaffAgreement stats={targetStats} />}</td>
          </tr>
        );
      })}
    </SettingsTable>
  );
}
