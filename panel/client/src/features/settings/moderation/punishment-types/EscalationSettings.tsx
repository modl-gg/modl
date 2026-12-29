import { useTranslation } from 'react-i18next';
import { Label } from '@/components/ui/Label';
import { Slider } from '@/components/ui/Slider';
import { PUNISHMENT_CATEGORY_LABEL_KEYS } from '@/features/punishment/punishment-category-labels';
import { OFFENDER_POINTS_MIN, offenderPointsScaleMax, withHabitualThreshold, withMediumThreshold } from '@/features/settings/moderation/punishment-types/offender-thresholds';
import type { CategoryStatusThresholds, StatusThresholds } from '@/features/ticket/ticket-settings';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsLoadGate, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { useStatusThresholdsDraft } from './use-punishment-settings-state';

type OffenderThresholds = CategoryStatusThresholds;

type ThresholdGroupId = keyof StatusThresholds;

type SetStatusThresholds = (update: (prev: StatusThresholds) => StatusThresholds) => void;

const MONTHS_PER_YEAR = 12;

function useMonthsLabel() {
  const { i18n } = useTranslation();
  return (months: number): string => {
    const inYears = months % MONTHS_PER_YEAR === 0;
    return new Intl.NumberFormat(i18n.language, {
      style: 'unit',
      unit: inYears ? 'year' : 'month',
      unitDisplay: 'long',
    }).format(inYears ? months / MONTHS_PER_YEAR : months);
  };
}

interface ThresholdSliderProps {
  id: string;
  label: string;
  value: number;
  valueLabel: string;
  min: number;
  max: number;
  disabled: boolean;
  onChange: (value: number) => void;
}

function ThresholdSlider({ id, label, value, valueLabel, min, max, disabled, onChange }: ThresholdSliderProps) {
  const labelId = `${id}-label`;
  return (
    <div className="space-y-2">
      <div className="flex justify-between gap-2">
        <Label id={labelId}>{label}</Label>
        <span className="text-sm text-muted-foreground tabular-nums" aria-hidden="true">{valueLabel}</span>
      </div>
      <Slider
        labelledBy={labelId}
        valueText={valueLabel}
        disabled={disabled}
        value={[value]}
        min={min}
        max={max}
        step={1}
        onValueChange={(values) => { onChange(values[0] ?? value); }}
      />
    </div>
  );
}

interface ThresholdGroupProps {
  group: ThresholdGroupId;
  title: string;
  thresholds: OffenderThresholds;
  saved: OffenderThresholds;
  setStatusThresholds: SetStatusThresholds;
}

function ThresholdGroup({ group, title, thresholds, saved, setStatusThresholds }: ThresholdGroupProps) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const monthsLabel = useMonthsLabel();
  const update = (changes: (current: OffenderThresholds) => Partial<OffenderThresholds>) => {
    setStatusThresholds((prev) => ({ ...prev, [group]: { ...prev[group], ...changes(prev[group]) } }));
  };
  const scaleMax = offenderPointsScaleMax(saved);

  return (
    <SettingsSection title={title}>
      <ThresholdSlider
        id={`${group}-medium`}
        label={t('settings.punishment.mediumOffender')}
        value={thresholds.medium}
        valueLabel={t('settings.punishment.pointsAtLeast', { value: thresholds.medium })}
        min={OFFENDER_POINTS_MIN}
        max={scaleMax}
        disabled={!canModify}
        onChange={(medium) => { update((current) => withMediumThreshold(current, medium, scaleMax)); }}
      />
      <ThresholdSlider
        id={`${group}-habitual`}
        label={t('settings.punishment.habitualOffender')}
        value={thresholds.habitual}
        valueLabel={t('settings.punishment.pointsAtLeast', { value: thresholds.habitual })}
        min={OFFENDER_POINTS_MIN}
        max={scaleMax}
        disabled={!canModify}
        onChange={(habitual) => { update((current) => withHabitualThreshold(current, habitual, scaleMax)); }}
      />
      <ThresholdSlider
        id={`${group}-point-expiry`}
        label={t('settings.punishment.pointExpiry')}
        value={thresholds.pointExpiryMonths}
        valueLabel={monthsLabel(thresholds.pointExpiryMonths)}
        min={1}
        max={60}
        disabled={!canModify}
        onChange={(pointExpiryMonths) => { update(() => ({ pointExpiryMonths })); }}
      />
    </SettingsSection>
  );
}

export default function EscalationSettings() {
  const { t } = useTranslation();
  const { draft, saved, load } = useStatusThresholdsDraft();

  return (
    <SettingsLoadGate loads={[load]}>
      <SettingsSections>
        <ThresholdGroup
          group="gameplay"
          title={t(PUNISHMENT_CATEGORY_LABEL_KEYS.gameplay)}
          thresholds={draft.value.gameplay}
          saved={saved.gameplay}
          setStatusThresholds={draft.update}
        />
        <ThresholdGroup
          group="social"
          title={t(PUNISHMENT_CATEGORY_LABEL_KEYS.social)}
          thresholds={draft.value.social}
          saved={saved.social}
          setStatusThresholds={draft.update}
        />
      </SettingsSections>
    </SettingsLoadGate>
  );
}
