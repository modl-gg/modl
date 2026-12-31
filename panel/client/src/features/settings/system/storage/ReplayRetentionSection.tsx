import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import { useReplayRetentionSettings, useUpdateReplayRetentionSettings } from '@/features/settings/system/retention-settings';
import { inclusiveRangeOf } from '@/api/proto-bounds';
import { wholeNumberInRange } from '@/lib/whole-number';
import { PatchReplayRetentionSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { AutoDeleteFields, type AutoDeleteDraft } from './AutoDeleteFields';
import { SettingsSection } from '../../layout/SettingsSections';
import { useSettingsDraft } from '../../save/use-settings-draft';

const REPLAY_DAYS = inclusiveRangeOf(PatchReplayRetentionSettingsRequestSchema.field.days);

type ReplayRetentionEnvelope = NonNullable<ReturnType<typeof useReplayRetentionSettings>['data']>;

const EMPTY_REPLAY_RETENTION: AutoDeleteDraft = { enabled: true, days: '' };

function replayRetentionOf(envelope: ReplayRetentionEnvelope): AutoDeleteDraft {
  return { enabled: envelope.data.enabled, days: String(envelope.data.days) };
}

export function useReplayRetentionDraft() {
  const replayRetention = useReplayRetentionSettings();
  const updateReplayRetention = useUpdateReplayRetentionSettings();
  const draft = useSettingsDraft({
    snapshot: replayRetention.data ?? undefined,
    fallback: EMPTY_REPLAY_RETENTION,
    valueOf: replayRetentionOf,
    isValid: (value) => !value.enabled || wholeNumberInRange(value.days, REPLAY_DAYS) !== null,
    save: async (value, base) => {
      const days = value.enabled ? wholeNumberInRange(value.days, REPLAY_DAYS) : base.data.days;
      if (days === null) return null;
      return updateReplayRetention.mutateAsync({ expectedVersion: base._meta.version, enabled: value.enabled, days });
    },
  });
  return { query: replayRetention, draft };
}

type ReplayRetention = ReturnType<typeof useReplayRetentionDraft>;

interface ReplayRetentionSectionProps {
  title: string;
  retention: ReplayRetention;
}

export function ReplayRetentionSection({ title, retention }: ReplayRetentionSectionProps) {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const { draft } = retention;

  return (
    <SettingsSection title={title}>
      <AutoDeleteFields
        id="replay-retention-enabled"
        texts={{
          label: t('settings.dataRetention.replaysEnabled'),
          hint: t('settings.dataRetention.replaysExemption'),
          offWarning: t('settings.dataRetention.replaysDisabledWarning'),
        }}
        value={draft.value}
        range={REPLAY_DAYS}
        disabled={!isSuperAdmin}
        onChange={(change) => { draft.update((current) => ({ ...current, ...change })); }}
      />
    </SettingsSection>
  );
}
