import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import { useDataRetentionSettings, useUpdateDataRetentionSettings } from '@/features/settings/system/retention-settings';
import {
  usePatchRetentionLimits,
  useRetentionLimits,
  type VersionedLimits,
} from '@/features/settings/system/operations';
import { inclusiveRangeOf } from '@/api/proto-bounds';
import { wholeNumberInRange } from '@/lib/whole-number';
import { PatchDataRetentionSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { DaysField } from './DaysField';
import { ReplayRetentionSection, useReplayRetentionDraft } from './ReplayRetentionSection';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { isSettingsLoadReady } from '../layout/settings-load';
import { changedLimitValues, limitDraftsOf, type LimitDrafts } from './operator-limit-drafts';
import { useSettingsDraft } from '../save/use-settings-draft';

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
const NO_LIMIT_DRAFTS: LimitDrafts = {};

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

function editableLimitsOf(limits: VersionedLimits): LimitDrafts {
  return limitDraftsOf(limits.limits);
}

function useRetentionDrafts() {
  const dataRetention = useDataRetentionSettings();
  const replayRetention = useReplayRetentionDraft();
  const retentionLimits = useRetentionLimits();
  const updateDataRetention = useUpdateDataRetentionSettings();
  const patchRetentionLimits = usePatchRetentionLimits();
  const limits = retentionLimits.data;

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

  const limitDrafts = useSettingsDraft({
    snapshot: limits,
    fallback: NO_LIMIT_DRAFTS,
    valueOf: editableLimitsOf,
    isValid: (drafts) => limits === undefined || changedLimitValues(drafts, limits.limits) !== null,
    save: async (drafts, base) => {
      const values = changedLimitValues(drafts, base.limits);
      if (values === null) return null;
      return patchRetentionLimits.mutateAsync({ expectedVersion: base.version, values });
    },
  });

  return { logs, replayRetention, limitDrafts, limits, loads: [dataRetention, replayRetention.query, retentionLimits] };
}

const DataRetentionSettings = () => {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const { logs, replayRetention, limitDrafts, limits, loads } = useRetentionDrafts();
  const disabled = !isSuperAdmin;

  if (!isSettingsLoadReady(loads) || limits === undefined) {
    return <SettingsLoadPlaceholder loads={loads} failureMessage={t('settings.dataRetention.loadFailed')} />;
  }

  return (
    <SettingsSections>
      <SettingsSection>
        <p className="text-sm text-muted-foreground">{t('settings.dataRetention.description')}</p>
        {LOG_FIELDS.map((field) => (
          <DaysField
            key={field}
            id={`retention-${field}`}
            label={t(LOG_LABEL_KEYS[field])}
            value={logs.value[field]}
            range={LOG_RANGES[field]}
            disabled={disabled}
            onChange={(value) => { logs.update((current) => ({ ...current, [field]: value })); }}
          />
        ))}
        {limits.limits.map((limit) => (
          <DaysField
            key={limit.id}
            id={`retention-limit-${limit.id}`}
            label={t(`settings.dataRetention.limits.${limit.id}.label`)}
            hint={limit.managed ? t('settings.operatorLimits.managedBy', { variable: limit.environmentVariable }) : undefined}
            value={limit.managed ? String(limit.value) : limitDrafts.value[limit.id] ?? String(limit.value)}
            range={limit}
            disabled={disabled || limit.managed}
            onChange={(value) => { limitDrafts.update((current) => ({ ...current, [limit.id]: value })); }}
          />
        ))}
      </SettingsSection>

      <ReplayRetentionSection title={t('settings.dataRetention.replays')} retention={replayRetention} />
    </SettingsSections>
  );
};

export default DataRetentionSettings;
