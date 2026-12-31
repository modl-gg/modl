import { queryOptions, useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  DataRetentionSettingsEnvelopeSchema,
  PatchDataRetentionSettingsRequestSchema,
  PatchReplayRetentionSettingsRequestSchema,
  ReplayRetentionSettingsEnvelopeSchema,
  type DataRetentionSettingsEnvelope,
  type ReplayRetentionSettingsEnvelope,
} from '@proto/modl/v1/settings_pb.ts';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { nullWithoutAccess, requiredSettingsData, toSettingsEnvelope, type SettingsEnvelope } from '../save/settings-envelope';
import { SETTINGS_STALE_MS, useVersionedSettingsSave } from '../save/versioned-settings';

const REPLAY_RETENTION_PATH = '/v1/panel/settings/replay-retention';
const DATA_RETENTION_PATH = '/v1/panel/settings/data-retention';

export interface ReplayRetentionSettings {
  enabled: boolean;
  days: number;
}

export interface DataRetentionSettings {
  chatLogDays: number;
  auditLogDays: number;
  voiceClipDays: number;
  voiceLogDays: number;
  attachedFilesExpire: boolean;
  attachedFileDays: number;
}

function toReplayRetention(envelope: ReplayRetentionSettingsEnvelope): SettingsEnvelope<ReplayRetentionSettings> {
  const { enabled, days } = requiredSettingsData(envelope);
  return { ...toSettingsEnvelope(envelope), data: { enabled, days } };
}

function toDataRetention(envelope: DataRetentionSettingsEnvelope): SettingsEnvelope<DataRetentionSettings> {
  const { chatLogDays, auditLogDays, voiceClipDays, voiceLogDays, attachedFilesExpire, attachedFileDays } = requiredSettingsData(envelope);
  return {
    ...toSettingsEnvelope(envelope),
    data: { chatLogDays, auditLogDays, voiceClipDays, voiceLogDays, attachedFilesExpire, attachedFileDays },
  };
}

const replayRetentionQuery = queryOptions({
  queryKey: [REPLAY_RETENTION_PATH],
  queryFn: async () => nullWithoutAccess(async () =>
    toReplayRetention(await protoFetch(ReplayRetentionSettingsEnvelopeSchema, REPLAY_RETENTION_PATH))),
  staleTime: SETTINGS_STALE_MS,
  refetchOnWindowFocus: false,
});

const dataRetentionQuery = queryOptions({
  queryKey: [DATA_RETENTION_PATH],
  queryFn: async () => nullWithoutAccess(async () =>
    toDataRetention(await protoFetch(DataRetentionSettingsEnvelopeSchema, DATA_RETENTION_PATH))),
  staleTime: SETTINGS_STALE_MS,
  refetchOnWindowFocus: false,
});

export function useReplayRetentionSettings() {
  return useQuery(replayRetentionQuery);
}

export function useDataRetentionSettings() {
  return useQuery(dataRetentionQuery);
}

export function useUpdateReplayRetentionSettings() {
  return useVersionedSettingsSave(replayRetentionQuery.queryKey, async ({ expectedVersion, ...settings }: ReplayRetentionSettings & { expectedVersion: number }) =>
    toReplayRetention(await protoSend(
      'PATCH',
      REPLAY_RETENTION_PATH,
      PatchReplayRetentionSettingsRequestSchema,
      create(PatchReplayRetentionSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), ...settings }),
      ReplayRetentionSettingsEnvelopeSchema,
    )));
}

export function useUpdateDataRetentionSettings() {
  return useVersionedSettingsSave(dataRetentionQuery.queryKey, async ({ expectedVersion, ...settings }: DataRetentionSettings & { expectedVersion: number }) =>
    toDataRetention(await protoSend(
      'PATCH',
      DATA_RETENTION_PATH,
      PatchDataRetentionSettingsRequestSchema,
      create(PatchDataRetentionSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), ...settings }),
      DataRetentionSettingsEnvelopeSchema,
    )));
}
