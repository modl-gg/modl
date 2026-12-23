import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Notice } from '@/components/ui/notice';
import { usePermissions } from '@/hooks/use-permissions';
import { useDataRetentionSettings, useUpdateDataRetentionSettings } from '@/hooks/data/settings';
import {
  usePatchRetentionLimits,
  useRetentionLimits,
  type OperatorLimitId,
  type OperatorLimitSetting,
  type VersionedLimits,
} from '@/hooks/data/operations';
import { inclusiveRangeOf } from '@/lib/proto-bounds';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';
import { PatchDataRetentionSettingsRequestSchema } from '@proto/modl/v1/settings_pb.ts';
import { DaysField } from './DaysField';
import { ReplayRetentionSection, useReplayRetentionDraft } from './ReplayRetentionSection';
import { SettingsLoading, SettingsSection, SettingsSections } from './layout/SettingsSections';
import { useSettingsDraft } from './save/use-settings-draft';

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

type LimitDrafts = Partial<Record<OperatorLimitId, string>>;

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

function limitDraftsOf(limits: VersionedLimits): LimitDrafts {
  return Object.fromEntries(limits.limits.filter((limit) => !limit.managed).map((limit) => [limit.id, String(limit.value)]));
}

function rangeOf(limit: OperatorLimitSetting): WholeNumberRange {
  return { min: limit.min, max: limit.max };
}

function parsedLimitValues(drafts: LimitDrafts, limits: VersionedLimits): Partial<Record<OperatorLimitId, number>> | null {
  const values: Partial<Record<OperatorLimitId, number>> = {};
  for (const limit of limits.limits) {
    if (limit.managed) continue;
    const parsed = wholeNumberInRange(drafts[limit.id] ?? String(limit.value), rangeOf(limit));
    if (parsed === null) return null;
    if (parsed !== limit.value) values[limit.id] = parsed;
  }
  return values;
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
    valueOf: limitDraftsOf,
    isValid: (drafts) => limits === undefined || parsedLimitValues(drafts, limits) !== null,
    save: async (drafts, base) => {
      const values = parsedLimitValues(drafts, base);
      if (values === null) return null;
      return patchRetentionLimits.mutateAsync({ expectedVersion: base.version, values });
    },
  });

  const loading = dataRetention.isPending || replayRetention.query.isPending || retentionLimits.isPending;
  const failed = !loading && ((dataRetention.data ?? null) === null || (replayRetention.query.data ?? null) === null || limits === undefined);
  const retry = () => {
    void dataRetention.refetch();
    void replayRetention.query.refetch();
    void retentionLimits.refetch();
  };

  return { logs, replayRetention, limitDrafts, limits, loading, failed, retry };
}

const DataRetentionSettings = () => {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const { logs, replayRetention, limitDrafts, limits, loading, failed, retry } = useRetentionDrafts();
  const disabled = !isSuperAdmin;

  if (loading) return <SettingsLoading />;
  if (failed || limits === undefined) {
    return (
      <div className="space-y-3">
        <Notice variant="error" announce>{t('settings.dataRetention.loadFailed')}</Notice>
        <Button type="button" variant="outline" size="sm" onClick={retry}>{t('common.retry')}</Button>
      </div>
    );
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
            range={rangeOf(limit)}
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
