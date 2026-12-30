import { useTranslation } from 'react-i18next';
import { useUpdateScreeningSettings, type ScreeningLimitsValue, type ScreeningSettingsState } from '@/features/settings/moderation/live-moderation/screening/screening-settings';
import { isConflictError } from '@/api/http-error';
import { SCREENING_LIMIT_BOUNDS } from '@/features/settings/moderation/live-moderation/screening/screening-connection';
import { LiveNumber } from '../LiveFields';
import { useSettingsDraft } from '../../../save/use-settings-draft';
import { screeningErrorMessageKey } from './screening-messages';
import { inRange } from '@/lib/whole-number';

const LIMIT_FIELDS: readonly { readonly key: keyof ScreeningLimitsValue; readonly label: string }[] = [
  { key: 'linesPerDay', label: 'settings.screening.limits.linesPerDay' },
  { key: 'tokensPerDay', label: 'settings.live.escalation.tokensPerDay' },
  { key: 'concurrentCalls', label: 'settings.ai.limits.concurrent' },
];

type VersionedLimits = Pick<ScreeningSettingsState, 'limits' | 'limitsVersion'>;

export function ScreeningLimitsFields({ settings }: { readonly settings: VersionedLimits }) {
  const { t } = useTranslation();
  const update = useUpdateScreeningSettings();
  const draft = useSettingsDraft<VersionedLimits, ScreeningLimitsValue>({
    snapshot: settings,
    fallback: settings.limits,
    valueOf: ({ limits }) => limits,
    isValid: (limits) => LIMIT_FIELDS.every(({ key }) => inRange(limits[key], SCREENING_LIMIT_BOUNDS[key])),
    save: async (limits, base) => update.mutateAsync({ limitsWrite: { expectedVersion: base.limitsVersion, limits } }),
    describeRejection: (error) => (isConflictError(error)
      ? null
      : t(screeningErrorMessageKey(error, 'settings.screening.limits.saveFailed'))),
  });
  return LIMIT_FIELDS.map(({ key, label }) => (
    <LiveNumber
      key={key}
      label={t(label)}
      value={draft.value[key]}
      range={SCREENING_LIMIT_BOUNDS[key]}
      disabled={update.isPending}
      onChange={(value) => {
        draft.update((current) => ({ ...current, [key]: value }));
      }}
    />
  ));
}
