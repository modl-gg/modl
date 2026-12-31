import { useTranslation } from 'react-i18next';
import type { OperatorLimitId } from '@/features/settings/system/operations';
import { NumberField } from '../../layout/SettingFields';
import type { LimitsDraft } from './use-limits-draft';

const LIMIT_TEXTS: Readonly<Record<OperatorLimitId, { readonly label: string; readonly unit: string | null; readonly hint?: string }>> = {
  maxUploadMb: { label: 'settings.storage.limits.maxUploadMb.label', unit: 'settings.replays.megabytes' },
  maxStorageGb: { label: 'settings.storage.limits.maxStorageGb.label', unit: 'settings.storage.gigabytes', hint: 'settings.storage.zeroIsUnlimited' },
  maxVisitorGb: { label: 'settings.storage.limits.maxVisitorGb.label', unit: 'settings.storage.gigabytes', hint: 'settings.storage.zeroIsUnlimited' },
  backupKeep: { label: 'settings.storage.limits.backupKeep.label', unit: null },
  backupHour: { label: 'settings.storage.limits.backupHour.label', unit: null },
  ipHistoryDays: { label: 'settings.dataRetention.limits.ipHistoryDays.label', unit: 'settings.dataRetention.days' },
  notificationDays: { label: 'settings.dataRetention.limits.notificationDays.label', unit: 'settings.dataRetention.days' },
};

interface LimitFieldsProps {
  ids: readonly OperatorLimitId[];
  draft: LimitsDraft;
  disabled: boolean;
}

export function LimitFields({ ids, draft, disabled }: LimitFieldsProps) {
  const { t } = useTranslation();
  return (
    <>
      {ids.flatMap((id) => draft.limits.get(id) ?? []).map((limit) => {
        const { label, unit, hint } = LIMIT_TEXTS[limit.id];
        return (
          <NumberField
            key={limit.id}
            layout="row"
            label={t(label)}
            unit={unit === null ? undefined : t(unit)}
            hint={limit.managed ? t('settings.operatorLimits.managedBy', { variable: limit.environmentVariable }) : hint !== undefined && t(hint)}
            range={limit}
            value={draft.valueOf(limit)}
            disabled={disabled || limit.managed}
            onChange={(value) => { draft.update(limit.id, value); }}
          />
        );
      })}
    </>
  );
}
