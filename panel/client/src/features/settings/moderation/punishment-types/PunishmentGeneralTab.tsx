import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { PUNISHMENT_CATEGORY_LABEL_KEYS } from '@/features/punishment/punishment-category-labels';
import type { CategoryStatusThresholds, StatusThresholds } from '@/features/ticket/ticket-settings';
import type { WholeNumberRange } from '@/lib/whole-number';
import { NumberCell } from '../../layout/NumberCell';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsLoadGate, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { SettingsTable } from '../../layout/SettingsTable';
import { HABITUAL_POINTS_RANGE, MEDIUM_POINTS_RANGE, POINT_EXPIRY_MONTHS_RANGE, withHabitualThreshold, withMediumThreshold } from './offender-thresholds';
import { usePunishmentDefaultsDraft, useStatusThresholdsDraft } from './use-punishment-settings-state';

type ThresholdId = keyof CategoryStatusThresholds;

interface ThresholdRow {
  readonly id: ThresholdId;
  readonly label: string;
  readonly range: WholeNumberRange;
  readonly change: (thresholds: CategoryStatusThresholds, value: number) => Partial<CategoryStatusThresholds>;
}

const CATEGORIES: readonly (keyof StatusThresholds)[] = ['social', 'gameplay'];

const ROWS: readonly ThresholdRow[] = [
  { id: 'medium', label: 'settings.punishment.mediumOffender', range: MEDIUM_POINTS_RANGE, change: withMediumThreshold },
  { id: 'habitual', label: 'settings.punishment.habitualOffender', range: HABITUAL_POINTS_RANGE, change: withHabitualThreshold },
  { id: 'pointExpiryMonths', label: 'settings.punishment.pointExpiry', range: POINT_EXPIRY_MONTHS_RANGE, change: (_, pointExpiryMonths) => ({ pointExpiryMonths }) },
];

function useThresholdText() {
  const { t, i18n } = useTranslation();
  const months = new Intl.NumberFormat(i18n.language, { style: 'unit', unit: 'month', unitDisplay: 'long' });
  return (id: ThresholdId, value: number): string => (id === 'pointExpiryMonths' ? months.format(value) : t('settings.punishment.pointsAtLeast', { value }));
}

function EscalationTable({ draft }: { draft: ReturnType<typeof useStatusThresholdsDraft>['draft'] }) {
  const { t } = useTranslation();
  const tableId = useId();
  const canModify = useSettingsPageCanModify();
  const thresholdText = useThresholdText();

  return (
    <SettingsTable
      className="max-sm:table-auto"
      head={(
        <>
          <td />
          {CATEGORIES.map((category) => <th key={category} id={`${tableId}-${category}`} scope="col">{t(PUNISHMENT_CATEGORY_LABEL_KEYS[category])}</th>)}
        </>
      )}
    >
      {ROWS.map(({ id, label, range, change }) => (
        <tr key={id}>
          <th id={`${tableId}-${id}`} scope="row" className="pr-6 text-left font-medium">{t(label)}</th>
          {CATEGORIES.map((category) => (
            <td key={category} className="whitespace-nowrap">
              <NumberCell
                labelledBy={`${tableId}-${id} ${tableId}-${category}`}
                text={thresholdText(id, draft.value[category][id])}
                range={range}
                value={draft.value[category][id]}
                disabled={!canModify}
                onChange={(value) => { draft.update((current) => ({ ...current, [category]: { ...current[category], ...change(current[category], value) } })); }}
              />
            </td>
          ))}
        </tr>
      ))}
    </SettingsTable>
  );
}

export function PunishmentGeneralTab() {
  const { t } = useTranslation();
  const silentSwitchId = useId();
  const canModify = useSettingsPageCanModify();
  const { draft: defaults, load: defaultsLoad } = usePunishmentDefaultsDraft();
  const { draft: thresholds, load: thresholdsLoad } = useStatusThresholdsDraft();

  return (
    <SettingsLoadGate loads={[defaultsLoad, thresholdsLoad]}>
      <SettingsSections>
        <SwitchRow
          id={silentSwitchId}
          label={t('settings.punishment.silentByDefault')}
          hint={t('settings.punishment.silentByDefaultHint')}
          checked={defaults.value.silent}
          disabled={!canModify}
          onChange={(silent) => { defaults.update({ silent }); }}
        />
        <SettingsSection title={t('settings.punishment.escalation')}>
          <EscalationTable draft={thresholds} />
        </SettingsSection>
      </SettingsSections>
    </SettingsLoadGate>
  );
}
