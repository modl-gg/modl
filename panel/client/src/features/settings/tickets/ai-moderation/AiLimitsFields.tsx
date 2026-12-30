import { useTranslation } from 'react-i18next';
import { useUpdateAiSettings, type AiSettingsState } from '@/features/settings/moderation/ai-connection/ai';
import { isConflictError } from '@/api/http-error';
import { AI_LIMIT_BOUNDS, AI_LIMIT_FIELDS, limitsFrom, type AiLimitField } from '@/features/settings/moderation/ai-connection/ai-connection';
import { aiErrorMessageKey } from '../../moderation/ai-connection/ai-messages';
import { AdvancedSettings } from '../../layout/AdvancedSettings';
import { NumberField } from '../../layout/SettingFields';
import { useSettingsDraft } from '../../save/use-settings-draft';

const FIELD_LABELS: Record<AiLimitField, string> = {
  callsPerHour: 'settings.ai.limits.callsPerHour',
  callsPerDay: 'settings.ai.limits.callsPerDay',
  reportsPerReporterPerHour: 'settings.ai.limits.perReporter',
  concurrentCalls: 'settings.ai.limits.concurrent',
  maxOutputTokens: 'settings.ai.limits.maxOutputTokens',
};

type VersionedLimits = Pick<AiSettingsState, 'limits' | 'limitsVersion'>;

function textOf({ limits }: VersionedLimits): Record<AiLimitField, string> {
  return {
    callsPerHour: limits.callsPerHour.toString(),
    callsPerDay: limits.callsPerDay.toString(),
    reportsPerReporterPerHour: limits.reportsPerReporterPerHour.toString(),
    concurrentCalls: limits.concurrentCalls.toString(),
    maxOutputTokens: limits.maxOutputTokens.toString(),
  };
}

export function AiLimitsFields({ settings }: { settings: VersionedLimits }) {
  const { t } = useTranslation();
  const update = useUpdateAiSettings();
  const draft = useSettingsDraft({
    snapshot: settings,
    fallback: textOf(settings),
    valueOf: textOf,
    isValid: (values) => limitsFrom(values) !== null,
    save: async (values, base): Promise<VersionedLimits | null> => {
      const limits = limitsFrom(values);
      if (limits === null) return null;
      return update.mutateAsync({ limitsWrite: { expectedVersion: base.limitsVersion, limits } });
    },
    describeRejection: (error) => (isConflictError(error) ? null : t(aiErrorMessageKey(error, 'settings.ai.limits.saveFailed'))),
  });
  const values = draft.value;

  return (
    <AdvancedSettings>
      {AI_LIMIT_FIELDS.map((field) => (
        <NumberField
          layout="row"
          key={field}
          label={t(FIELD_LABELS[field])}
          range={AI_LIMIT_BOUNDS[field]}
          value={values[field]}
          onChange={(value) => { draft.update((current) => ({ ...current, [field]: value })); }}
        />
      ))}
    </AdvancedSettings>
  );
}
