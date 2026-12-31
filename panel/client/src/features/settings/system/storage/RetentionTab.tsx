import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import { useDataRetentionSettings, useUpdateDataRetentionSettings } from '@/features/settings/system/retention-settings';
import type { OperatorLimitId } from '@/features/settings/system/operations';
import { inclusiveRangeOf } from '@/api/proto-bounds';
import { wholeNumberInRange } from '@/lib/whole-number';
import { PatchDataRetentionSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { AutoDeleteFields, type AutoDeleteDraft } from './AutoDeleteFields';
import { DaysField } from './DaysField';
import { ReplayRetentionSection, useReplayRetentionDraft } from './ReplayRetentionSection';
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

const FILE_DAYS = inclusiveRangeOf(PatchDataRetentionSettingsRequestSchema.field.attachedFileDays);

const LOG_FIELDS: readonly LogRetentionField[] = ['chatLogDays', 'auditLogDays', 'voiceClipDays', 'voiceLogDays'];

const LOG_LABEL_KEYS: Readonly<Record<LogRetentionField, string>> = {
  chatLogDays: 'settings.dataRetention.chatLogs',
  auditLogDays: 'settings.dataRetention.auditLog',
  voiceClipDays: 'settings.dataRetention.voiceClips',
  voiceLogDays: 'settings.dataRetention.voiceLogs',
};

type DataRetentionEnvelope = NonNullable<ReturnType<typeof useDataRetentionSettings>['data']>;

type LogRetentionDraft = Readonly<Record<LogRetentionField, string>>;

interface DataRetentionDraft {
  readonly logs: LogRetentionDraft;
  readonly files: AutoDeleteDraft;
}

const EMPTY_DATA_RETENTION: DataRetentionDraft = {
  logs: { chatLogDays: '', auditLogDays: '', voiceClipDays: '', voiceLogDays: '' },
  files: { enabled: true, days: '' },
};
export const RETENTION_LIMITS: readonly OperatorLimitId[] = ['ipHistoryDays', 'notificationDays'];

function dataRetentionOf({ data }: DataRetentionEnvelope): DataRetentionDraft {
  return {
    logs: {
      chatLogDays: String(data.chatLogDays),
      auditLogDays: String(data.auditLogDays),
      voiceClipDays: String(data.voiceClipDays),
      voiceLogDays: String(data.voiceLogDays),
    },
    files: { enabled: data.attachedFilesExpire, days: String(data.attachedFileDays) },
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

function parsedFileRetention({ enabled, days }: AutoDeleteDraft, savedDays: number) {
  const attachedFileDays = enabled ? wholeNumberInRange(days, FILE_DAYS) : savedDays;
  return attachedFileDays === null ? null : { attachedFilesExpire: enabled, attachedFileDays };
}

function useRetentionDrafts() {
  const dataRetention = useDataRetentionSettings();
  const replayRetention = useReplayRetentionDraft();
  const updateDataRetention = useUpdateDataRetentionSettings();

  const draft = useSettingsDraft({
    snapshot: dataRetention.data ?? undefined,
    fallback: EMPTY_DATA_RETENTION,
    valueOf: dataRetentionOf,
    isValid: ({ logs, files }) => parsedLogRetention(logs) !== null && parsedFileRetention(files, FILE_DAYS.min) !== null,
    save: async ({ logs, files }, base) => {
      const logValues = parsedLogRetention(logs);
      const fileValues = parsedFileRetention(files, base.data.attachedFileDays);
      if (logValues === null || fileValues === null) return null;
      return updateDataRetention.mutateAsync({ expectedVersion: base._meta.version, ...logValues, ...fileValues });
    },
  });

  return { draft, replayRetention, loads: [dataRetention, replayRetention.query] };
}

interface RetentionTabProps {
  limits: LimitsDraft;
  limitsLoad: SettingsLoad;
}

export function RetentionTab({ limits, limitsLoad }: RetentionTabProps) {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const { draft, replayRetention, loads: draftLoads } = useRetentionDrafts();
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
            value={draft.value.logs[field]}
            range={LOG_RANGES[field]}
            disabled={disabled}
            onChange={(value) => { draft.update((current) => ({ ...current, logs: { ...current.logs, [field]: value } })); }}
          />
        ))}
        <LimitFields ids={RETENTION_LIMITS} draft={limits} disabled={disabled} />
      </SettingsSection>

      <ReplayRetentionSection title={t('settings.dataRetention.replays')} retention={replayRetention} />

      <SettingsSection title={t('settings.dataRetention.files')}>
        <AutoDeleteFields
          id="file-retention-enabled"
          texts={{
            label: t('settings.dataRetention.filesEnabled'),
            hint: t('settings.dataRetention.filesExemption'),
            offWarning: t('settings.dataRetention.filesDisabledWarning'),
          }}
          value={draft.value.files}
          range={FILE_DAYS}
          disabled={disabled}
          onChange={(change) => { draft.update((current) => ({ ...current, files: { ...current.files, ...change } })); }}
        />
      </SettingsSection>
    </SettingsSections>
  );
}
