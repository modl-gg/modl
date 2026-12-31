import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import { useDataRetentionSettings, useUpdateDataRetentionSettings } from '@/features/settings/system/retention-settings';
import type { OperatorLimitId } from '@/features/settings/system/operations';
import { inclusiveRangeOf } from '@/api/proto-bounds';
import { wholeNumberInRange } from '@/lib/whole-number';
import { PatchDataRetentionSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { DaysField } from '../DaysField';
import { ReplayRetentionSection, useReplayRetentionDraft } from '../ReplayRetentionSection';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { isSettingsLoadReady, type SettingsLoad } from '../../layout/settings-load';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { LimitFields } from './LimitFields';
import type { LimitsDraft } from './use-limits-draft';

const LOG_RANGES = {
  chatLogDays: inclusiveRangeOf(PatchDataRetentionSettingsRequestSchema.field.chatLogDays),
  auditLogDays: inclusiveRangeOf(PatchDataRetentionSettingsRequestSchema.field.auditLogDays),
  voiceClipDays: inclusiveRangeOf(PatchDataRetentionSettingsRequestSchema.field.voiceClipDays),
  voiceLogDays: inclusiveRangeOf(PatchDataRetentionSettingsRequestSchema.field.voiceLogDays),
} as const;

type LogRetentionField = keyof typeof LOG_RANGES;

const LOG_FIELDS: readonly LogRetentionField[] = ['chatLogDays', 'auditLogDays', 'voiceClipDays', 'voiceLogDays'];

const LOG_LABEL_KEYS: Readonly<Record<LogRetentionField, string>> = {
  chatLogDays: 'settings.dataRetention.chatLogs',
  auditLogDays: 'settings.dataRetention.auditLog',
  voiceClipDays: 'settings.dataRetention.voiceClips',
  voiceLogDays: 'settings.dataRetention.voiceLogs',
};

type DataRetentionEnvelope = NonNullable<ReturnType<typeof useDataRetentionSettings>['data']>;

type LogRetentionDraft = Readonly<Record<LogRetentionField, string>>;

const EMPTY_LOG_RETENTION: LogRetentionDraft = { chatLogDays: '', auditLogDays: '', voiceClipDays: '', voiceLogDays: '' };
export const RETENTION_LIMITS: readonly OperatorLimitId[] = ['ipHistoryDays', 'notificationDays'];

function logRetentionOf(envelope: DataRetentionEnvelope): LogRetentionDraft {
  return {
    chatLogDays: String(envelope.data.chatLogDays),
    auditLogDays: String(envelope.data.auditLogDays),
    voiceClipDays: String(envelope.data.voiceClipDays),
    voiceLogDays: String(envelope.data.voiceLogDays),
  };
}

function parsedLogRetention(draft: LogRetentionDraft): Record<LogRetentionField, number> | null {
  const chatLogDays = wholeNumberInRange(draft.chatLogDays, LOG_RANGES.chatLogDays);
  const auditLogDays = wholeNumberInRange(draft.auditLogDays, LOG_RANGES.auditLogDays);
  const voiceClipDays = wholeNumberInRange(draft.voiceClipDays, LOG_RANGES.voiceClipDays);
  const voiceLogDays = wholeNumberInRange(draft.voiceLogDays, LOG_RANGES.voiceLogDays);
  if (chatLogDays === null || auditLogDays === null || voiceClipDays === null || voiceLogDays === null) return null;
  return { chatLogDays, auditLogDays, voiceClipDays, voiceLogDays };
}

function useRetentionDrafts() {
  const dataRetention = useDataRetentionSettings();
  const replayRetention = useReplayRetentionDraft();
  const updateDataRetention = useUpdateDataRetentionSettings();

  const logs = useSettingsDraft({
    snapshot: dataRetention.data ?? undefined,
    fallback: EMPTY_LOG_RETENTION,
    valueOf: logRetentionOf,
    isValid: (draft) => parsedLogRetention(draft) !== null,
    save: async (draft, base) => {
      const values = parsedLogRetention(draft);
      if (values === null) return null;
      return updateDataRetention.mutateAsync({ expectedVersion: base._meta.version, ...values });
    },
  });

  return { logs, replayRetention, loads: [dataRetention, replayRetention.query] };
}

interface RetentionTabProps {
  limits: LimitsDraft;
  limitsLoad: SettingsLoad;
}

export function RetentionTab({ limits, limitsLoad }: RetentionTabProps) {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const { logs, replayRetention, loads: draftLoads } = useRetentionDrafts();
  const loads = [...draftLoads, limitsLoad];
  const ownerOnly = useOwnerOnlyHint();
  const disabled = !isSuperAdmin;

  if (!isSettingsLoadReady(loads)) {
    return <SettingsLoadPlaceholder loads={loads} failureMessage={t('settings.dataRetention.loadFailed')} />;
  }

  return (
    <SettingsSections>
      <SettingsSection hint={ownerOnly}>
        <p className="text-sm text-muted-foreground">{t('settings.dataRetention.description')}</p>
        {LOG_FIELDS.map((field) => (
          <DaysField
            key={field}
            label={t(LOG_LABEL_KEYS[field])}
            value={logs.value[field]}
            range={LOG_RANGES[field]}
            disabled={disabled}
            onChange={(value) => { logs.update((current) => ({ ...current, [field]: value })); }}
          />
        ))}
        <LimitFields ids={RETENTION_LIMITS} draft={limits} disabled={disabled} />
      </SettingsSection>

      <ReplayRetentionSection title={t('settings.dataRetention.replays')} retention={replayRetention} />
    </SettingsSections>
  );
}
