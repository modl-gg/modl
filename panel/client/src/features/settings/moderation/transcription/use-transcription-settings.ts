import { create } from '@bufbuild/protobuf';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  SaveTranscriptionConnectionRequestSchema,
  TestTranscriptionConnectionRequestSchema,
  TranscriptionSettingsResponseSchema,
  TranscriptionTestResponseSchema,
  UpdateTranscriptionSettingsRequestSchema,
  type LiveTranscriptionLimits,
  type TranscriptionConnectionInfo as TranscriptionConnectionInfoMessage,
  type TranscriptionHealth,
  type TranscriptionLimits,
  type TranscriptionProviderInfo,
  type TranscriptionSettingsResponse,
  type TranscriptionTestResponse,
} from '@proto/modl/v1/transcription_pb.ts';
import { apiErrorCode, isConflictError } from '@/api/http-error';
import { invalidateTargets, SETTINGS_TARGETS } from '@/api/realtime/realtime-invalidation-targets';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { tsToIso, toNum } from '@/api/proto-ui';
import { optionalField } from '@/lib/defined-fields';
import { DEFAULT_LIVE_TRANSCRIPTION_LIMITS, DEFAULT_TRANSCRIPTION_LIMITS } from '@/features/settings/moderation/transcription/transcription-settings';
import {
  draftMessage,
  FAILURES,
  GROUPS,
  READINESS,
  RESOLVED_SCOPES,
  type AiConnectionInfo,
  type AiDraftInput,
  type AiFailureId,
  type AiManaged,
  type AiProvider,
  type AiReadinessId,
  type AiResolvedScopeId,
} from '../ai-connection/ai';
import {
  acknowledgementInputs,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequest,
  type AcknowledgementRequirements,
  type ProcessingAcknowledgementValue,
} from '../acknowledgements';

export const TRANSCRIPTION_SETTINGS_PATH = '/v1/panel/settings/transcription';
export const TRANSCRIPTION_MODELS_PATH = `${TRANSCRIPTION_SETTINGS_PATH}/models`;
const TRANSCRIPTION_QUERY_KEY = [TRANSCRIPTION_SETTINGS_PATH] as const;

export interface TranscriptionProvider extends AiProvider {
  trainsOnDataByDefault: boolean;
  listsModels: boolean;
}

export interface TranscriptionConnectionInfo extends AiConnectionInfo {
  languages: string[];
}

export interface TranscriptionLimitsValue {
  minutesPerHour: number;
  minutesPerDay: number;
  concurrentJobs: number;
  maxMinutesPerClip: number;
  autoPerReporterPerHour: number;
  manualPerStaffPerHour: number;
}

export interface LiveTranscriptionLimitsValue {
  minutesPerHour: number;
  minutesPerDay: number;
  concurrentJobs: number;
}

export interface TranscriptionHealthState {
  lastSuccessAt: string | null;
  lastFailure: AiFailureId | null;
  pausedUntil: string | null;
  reportSecondsToday: number;
  liveSecondsToday: number;
}

export interface TranscriptionSettingsState {
  providers: TranscriptionProvider[];
  activeProvider: string | null;
  connections: TranscriptionConnectionInfo[];
  managed: AiManaged;
  readiness: AiReadinessId;
  limits: TranscriptionLimitsValue;
  liveLimits: LiveTranscriptionLimitsValue;
  pricePerAudioMinute: number | null;
  limitsVersion: number;
  acknowledgements: ProcessingAcknowledgementValue[];
  acknowledgementRequirements: AcknowledgementRequirements;
  hintTerms: string[];
  health: TranscriptionHealthState;
}

export interface TranscriptionTestResult {
  success: boolean;
  failure: AiFailureId | null;
  text: string;
  latencyMs: number;
  resolvedScope: AiResolvedScopeId | null;
}

export interface TranscriptionDraftInput extends AiDraftInput {
  languages: string[];
}

export interface TranscriptionConnectionSave {
  provider: string;
  baseUrl?: string;
  apiKey?: string;
  model?: string;
  languages: string[];
  activate: boolean;
  acknowledge: AcknowledgementRequest[];
}

export interface TranscriptionLimitsWrite {
  expectedVersion: number;
  limits: TranscriptionLimitsValue;
  liveLimits: LiveTranscriptionLimitsValue;
  pricePerAudioMinute: number | null;
}

export interface TranscriptionSettingsUpdate {
  activeProvider?: string;
  limitsWrite?: TranscriptionLimitsWrite;
  acknowledge?: AcknowledgementRequest[];
  hintTerms?: string[];
}

export type TranscriptionSaveErrorId =
  | 'notReady'
  | 'managedByConfig'
  | 'providerUnknown'
  | 'limitsInvalid'
  | 'languageInvalid'
  | 'hintsInvalid'
  | 'acknowledgementRequired';

const SAVE_ERROR_CODES: ReadonlyMap<string, TranscriptionSaveErrorId> = new Map([
  ['TRANSCRIPTION_NOT_READY', 'notReady'],
  ['TRANSCRIPTION_MANAGED_BY_CONFIG', 'managedByConfig'],
  ['TRANSCRIPTION_PROVIDER_UNKNOWN', 'providerUnknown'],
  ['TRANSCRIPTION_LIMITS_INVALID', 'limitsInvalid'],
  ['TRANSCRIPTION_LANGUAGE_INVALID', 'languageInvalid'],
  ['TRANSCRIPTION_HINT_TERMS_INVALID', 'hintsInvalid'],
  ['ACKNOWLEDGEMENT_REQUIRED', 'acknowledgementRequired'],
]);

function toProvider(info: TranscriptionProviderInfo): TranscriptionProvider {
  return {
    id: info.id,
    displayName: info.displayName,
    group: GROUPS[info.group],
    endpoints: info.defaultBaseUrl === '' ? [] : [{ region: 'global', baseUrl: info.defaultBaseUrl }],
    baseUrlEditable: info.baseUrlEditable,
    apiKeyRequired: info.apiKeyRequired,
    keyPageUrl: info.keyPageUrl ?? null,
    trainsOnDataByDefault: info.capabilities?.trainsOnDataByDefault ?? false,
    listsModels: info.listsModels,
  };
}

function toConnection(info: TranscriptionConnectionInfoMessage): TranscriptionConnectionInfo {
  return {
    provider: info.provider,
    baseUrl: info.baseUrl,
    hasApiKey: info.hasApiKey,
    model: info.model ?? null,
    outputMode: null,
    verifiedAt: tsToIso(info.verifiedAt),
    liveModel: null,
    livePrices: null,
    resolvedScope: RESOLVED_SCOPES[info.resolvedScope],
    languages: [...info.languages],
  };
}

function toLimits(limits: TranscriptionLimits | undefined): TranscriptionLimitsValue {
  if (!limits) return DEFAULT_TRANSCRIPTION_LIMITS;
  return {
    minutesPerHour: limits.minutesPerHour,
    minutesPerDay: limits.minutesPerDay,
    concurrentJobs: limits.concurrentJobs,
    maxMinutesPerClip: limits.maxMinutesPerClip,
    autoPerReporterPerHour: limits.autoPerReporterPerHour,
    manualPerStaffPerHour: limits.manualPerStaffPerHour,
  };
}

function toLiveLimits(limits: LiveTranscriptionLimits | undefined): LiveTranscriptionLimitsValue {
  if (!limits) return DEFAULT_LIVE_TRANSCRIPTION_LIMITS;
  return { minutesPerHour: limits.minutesPerHour, minutesPerDay: limits.minutesPerDay, concurrentJobs: limits.concurrentJobs };
}

function toHealth(health: TranscriptionHealth | undefined): TranscriptionHealthState {
  return {
    lastSuccessAt: tsToIso(health?.lastSuccessAt),
    lastFailure: health ? FAILURES[health.lastFailure] : null,
    pausedUntil: tsToIso(health?.pausedUntil),
    reportSecondsToday: toNum(health?.reportSecondsToday ?? 0n),
    liveSecondsToday: toNum(health?.liveSecondsToday ?? 0n),
  };
}

function toSettings(response: TranscriptionSettingsResponse): TranscriptionSettingsState {
  return {
    providers: response.providers.map(toProvider),
    activeProvider: response.activeProvider ?? null,
    connections: response.connections.map(toConnection),
    managed: {
      provider: response.managed?.provider ?? false,
      apiKey: response.managed?.apiKey ?? false,
      model: response.managed?.model ?? false,
      baseUrl: response.managed?.baseUrl ?? false,
    },
    readiness: READINESS[response.readiness],
    limits: toLimits(response.limits),
    liveLimits: toLiveLimits(response.liveLimits),
    pricePerAudioMinute: response.prices?.perAudioMinute ?? null,
    limitsVersion: toNum(response.limitsVersion),
    acknowledgements: toAcknowledgements(response.acknowledgements),
    acknowledgementRequirements: toRequirements(response.acknowledgementRequirements),
    hintTerms: [...response.hintTerms],
    health: toHealth(response.health),
  };
}

function toTestResult(response: TranscriptionTestResponse): TranscriptionTestResult {
  return {
    success: response.success,
    failure: FAILURES[response.failure],
    text: response.text,
    latencyMs: toNum(response.latencyMs),
    resolvedScope: RESOLVED_SCOPES[response.resolvedScope],
  };
}

export function classifyTranscriptionSaveFailure(error: unknown): TranscriptionSaveErrorId | null {
  return SAVE_ERROR_CODES.get(apiErrorCode(error) ?? '') ?? null;
}

export function useTranscriptionSettings(enabled: boolean) {
  return useQuery({
    queryKey: TRANSCRIPTION_QUERY_KEY,
    queryFn: async () => toSettings(await protoFetch(TranscriptionSettingsResponseSchema, TRANSCRIPTION_SETTINGS_PATH)),
    enabled,
    staleTime: 30_000,
    refetchOnWindowFocus: false,
  });
}

function useTranscriptionMutation<Input>(send: (input: Input) => Promise<TranscriptionSettingsResponse>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: Input) => toSettings(await send(input)),
    onSuccess: (state) => {
      queryClient.setQueryData(TRANSCRIPTION_QUERY_KEY, state);
      void invalidateTargets(queryClient, SETTINGS_TARGETS);
    },
    onError: (error) => {
      if (classifyTranscriptionSaveFailure(error) === 'managedByConfig' || isConflictError(error)) {
        void queryClient.invalidateQueries({ queryKey: TRANSCRIPTION_QUERY_KEY });
      }
    },
  });
}

export function useSaveTranscriptionConnection() {
  return useTranscriptionMutation(async ({ provider, baseUrl, apiKey, model, languages, activate, acknowledge }: TranscriptionConnectionSave) => protoSend(
    'PUT',
    `${TRANSCRIPTION_SETTINGS_PATH}/connections/${encodeURIComponent(provider)}`,
    SaveTranscriptionConnectionRequestSchema,
    create(SaveTranscriptionConnectionRequestSchema, {
      activate,
      languages,
      acknowledgements: acknowledgementInputs(acknowledge),
      ...optionalField('baseUrl', baseUrl),
      ...optionalField('apiKey', apiKey),
      ...optionalField('model', model),
    }),
    TranscriptionSettingsResponseSchema,
  ));
}

export function useRemoveTranscriptionConnection() {
  return useTranscriptionMutation(async (provider: string) => protoFetch(
    TranscriptionSettingsResponseSchema,
    `${TRANSCRIPTION_SETTINGS_PATH}/connections/${encodeURIComponent(provider)}`,
    { method: 'DELETE' },
  ));
}

export function useUpdateTranscriptionSettings() {
  return useTranscriptionMutation(async ({ activeProvider, limitsWrite, acknowledge, hintTerms }: TranscriptionSettingsUpdate) => protoSend(
    'PUT',
    TRANSCRIPTION_SETTINGS_PATH,
    UpdateTranscriptionSettingsRequestSchema,
    create(UpdateTranscriptionSettingsRequestSchema, {
      acknowledgements: acknowledgementInputs(acknowledge ?? []),
      ...optionalField('activeProvider', activeProvider),
      ...optionalField('limitsUpdate', limitsWrite && {
        expectedVersion: BigInt(limitsWrite.expectedVersion),
        limits: limitsWrite.limits,
        liveLimits: limitsWrite.liveLimits,
        prices: limitsWrite.pricePerAudioMinute === null ? {} : { perAudioMinute: limitsWrite.pricePerAudioMinute },
      }),
      ...optionalField('hintsUpdate', hintTerms && { hintTerms }),
    }),
    TranscriptionSettingsResponseSchema,
  ));
}

export function useTestTranscriptionConnection() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (draft: TranscriptionDraftInput): Promise<TranscriptionTestResult> => toTestResult(await protoSend(
      'POST',
      `${TRANSCRIPTION_SETTINGS_PATH}/test`,
      TestTranscriptionConnectionRequestSchema,
      create(TestTranscriptionConnectionRequestSchema, {
        connection: { connection: draftMessage(draft), languages: draft.languages },
      }),
      TranscriptionTestResponseSchema,
    )),
    onSuccess: (result) => {
      if (result.success) {
        void queryClient.invalidateQueries({ queryKey: TRANSCRIPTION_QUERY_KEY });
      }
    },
  });
}
