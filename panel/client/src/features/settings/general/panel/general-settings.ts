import { useCallback } from 'react';
import { queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  ApiKeyExistsResponseSchema,
  ApiKeyGenerateResponseSchema,
  ApiKeyRevealResponseSchema,
  GeneralSettingsEnvelopeSchema,
  PatchGeneralSettingsRequestSchema,
  UploadIconResponseSchema,
  type GeneralSettingsEnvelope,
} from '@proto/modl/v1/settings_pb.ts';
import { ApiHttpError, isConflictError } from '@/api/http-error';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries';
import type { QueryGate } from '@/api/query-gate';
import { settingsVersion } from '../../save/settings-envelope';
import { useVersionedSettingsSave } from '../../save/versioned-settings';

const GENERAL_SETTINGS_PATH = '/v1/panel/settings/general';

export interface GeneralSettingsSnapshot {
  serverDisplayName: string;
  defaultLanguage: string;
  homepageIconUrl: string;
  panelIconUrl: string;
  publicUrl: string;
  publicUrlManagedByConfig: boolean;
  serverNameManaged: boolean;
  version: number;
}

export type GeneralSettingsChanges = Partial<Pick<
  GeneralSettingsSnapshot,
  'serverDisplayName' | 'defaultLanguage' | 'homepageIconUrl' | 'panelIconUrl' | 'publicUrl'
>>;

function toGeneralSettingsSnapshot({ data, meta }: GeneralSettingsEnvelope): GeneralSettingsSnapshot {
  return {
    serverDisplayName: data?.serverDisplayName ?? '',
    defaultLanguage: data?.defaultLanguage ?? '',
    homepageIconUrl: data?.homepageIconUrl ?? '',
    panelIconUrl: data?.panelIconUrl ?? '',
    publicUrl: data?.publicUrl ?? '',
    publicUrlManagedByConfig: data?.publicUrlManagedByConfig ?? false,
    serverNameManaged: data?.serverNameManaged ?? false,
    version: settingsVersion(meta),
  };
}

const generalSettingsQuery = queryOptions({
  queryKey: [GENERAL_SETTINGS_PATH],
  queryFn: async () => toGeneralSettingsSnapshot(await protoFetch(GeneralSettingsEnvelopeSchema, GENERAL_SETTINGS_PATH)),
  refetchOnWindowFocus: false,
  refetchOnMount: 'always',
});

export function useGeneralSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...generalSettingsQuery, enabled });
}

export function usePatchGeneralSettings() {
  return useVersionedSettingsSave(generalSettingsQuery.queryKey, async ({ expectedVersion, changes }: { expectedVersion: number; changes: GeneralSettingsChanges }) =>
    toGeneralSettingsSnapshot(await protoSend(
      'PATCH',
      GENERAL_SETTINGS_PATH,
      PatchGeneralSettingsRequestSchema,
      create(PatchGeneralSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), ...changes }),
      GeneralSettingsEnvelopeSchema,
    )), [PUBLIC_SETTINGS_QUERY_KEY]);
}

export type ServerIconKind = 'homepage' | 'panel';

export function useUploadServerIcon() {
  return useMutation({
    mutationFn: async ({ kind, file }: { kind: ServerIconKind; file: File }): Promise<string> => {
      const formData = new FormData();
      formData.append('icon', file);
      const uploaded = await protoFetch(UploadIconResponseSchema, `/v1/panel/settings/upload-icon?iconType=${kind}`, { method: 'POST', body: formData });
      return uploaded.url;
    },
  });
}

export type PanelUrlSaveOutcome = 'saved' | 'invalid' | 'conflict' | 'failed';

export function panelUrlSaveFailure(error: unknown): Exclude<PanelUrlSaveOutcome, 'saved'> {
  if (error instanceof ApiHttpError && error.status === 400) return 'invalid';
  if (isConflictError(error)) return 'conflict';
  return 'failed';
}

const API_KEY_PATH = '/v1/panel/settings/api-keys/panel';
const API_KEY_STATUS_QUERY_KEY = [API_KEY_PATH, 'exists'] as const;
const API_KEY_SECRET_QUERY_KEY = [API_KEY_PATH, 'secret'] as const;

export interface ApiKeyStatus {
  exists: boolean;
  managedByConfig: boolean;
}

export function useApiKeyStatus(enabled: boolean) {
  return useQuery<ApiKeyStatus>({
    queryKey: API_KEY_STATUS_QUERY_KEY,
    queryFn: async () => {
      const status = await protoFetch(ApiKeyExistsResponseSchema, `${API_KEY_PATH}/exists`);
      return { exists: status.exists, managedByConfig: status.managedByConfig };
    },
    enabled,
    staleTime: 60_000,
  });
}

async function fetchApiKeySecret(): Promise<string> {
  return (await protoFetch(ApiKeyRevealResponseSchema, `${API_KEY_PATH}/reveal`)).apiKey;
}

export function useApiKeySecret() {
  const queryClient = useQueryClient();
  const { data, isFetching } = useQuery({
    queryKey: API_KEY_SECRET_QUERY_KEY,
    queryFn: fetchApiKeySecret,
    enabled: (query) => query.state.data !== undefined,
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
  });
  const fetchSecret = useCallback(
    async () => queryClient.query({ queryKey: API_KEY_SECRET_QUERY_KEY, queryFn: fetchApiKeySecret, staleTime: Infinity }),
    [queryClient],
  );
  return { secret: data ?? null, isFetching, fetchSecret };
}

export function useGenerateApiKey() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<string> =>
      (await protoFetch(ApiKeyGenerateResponseSchema, `${API_KEY_PATH}/generate`, { method: 'POST' })).apiKey,
    onSuccess: async (apiKey) => {
      queryClient.setQueryData(API_KEY_SECRET_QUERY_KEY, apiKey);
      return queryClient.invalidateQueries({ queryKey: API_KEY_STATUS_QUERY_KEY });
    },
  });
}
