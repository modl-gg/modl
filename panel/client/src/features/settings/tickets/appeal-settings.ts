import { queryOptions, useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import { AppealSettingsEnvelopeSchema, PatchAppealSettingsRequestSchema, type AppealSettingsEnvelope } from '@proto/modl/v1/settings_pb.ts';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { nullWithoutAccess, requiredSettingsData, toSettingsEnvelope, type SettingsEnvelope } from '../save/settings-envelope';
import { SETTINGS_STALE_MS, useVersionedSettingsSave } from '../save/versioned-settings';

const APPEAL_SETTINGS_PATH = '/v1/panel/settings/appeals';

export interface AppealSettings {
  codeRequired: boolean;
  appealsPerPunishment: number;
}

function toAppealSettings(envelope: AppealSettingsEnvelope): SettingsEnvelope<AppealSettings> {
  const { codeRequired, appealsPerPunishment } = requiredSettingsData(envelope);
  return { ...toSettingsEnvelope(envelope), data: { codeRequired, appealsPerPunishment } };
}

const appealSettingsQuery = queryOptions({
  queryKey: [APPEAL_SETTINGS_PATH],
  queryFn: async () => nullWithoutAccess(async () =>
    toAppealSettings(await protoFetch(AppealSettingsEnvelopeSchema, APPEAL_SETTINGS_PATH))),
  staleTime: SETTINGS_STALE_MS,
  refetchOnWindowFocus: false,
});

export function useAppealSettings() {
  return useQuery(appealSettingsQuery);
}

export function useUpdateAppealSettings() {
  return useVersionedSettingsSave(appealSettingsQuery.queryKey, async ({ expectedVersion, ...settings }: AppealSettings & { expectedVersion: number }) =>
    toAppealSettings(await protoSend(
      'PATCH',
      APPEAL_SETTINGS_PATH,
      PatchAppealSettingsRequestSchema,
      create(PatchAppealSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), ...settings }),
      AppealSettingsEnvelopeSchema,
    )));
}
