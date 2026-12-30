import { create } from '@bufbuild/protobuf';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  SaveScreeningConnectionRequestSchema,
  ScreeningSettingsResponseSchema,
  ScreeningTestResponseSchema,
  TestScreeningConnectionRequestSchema,
  UpdateScreeningSettingsRequestSchema,
  type SaveScreeningConnectionRequest,
  type ScreeningHealth,
  type ScreeningLimits,
  type ScreeningSettingsResponse,
  type ScreeningTestResponse,
} from '@proto/modl/v1/screening_pb.ts';
import { apiErrorCode, isConflictError } from '@/api/http-error';
import { invalidateTargets, SETTINGS_TARGETS } from '@/api/realtime/realtime-invalidation-targets';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { tsToIso, toNum } from '@/api/proto-ui';
import { optionalField } from '@/lib/defined-fields';
import { FAILURES, READINESS, RESOLVED_SCOPES, type AiFailureId, type AiReadinessId, type AiResolvedScopeId } from '../../ai-connection/ai';
import {
  acknowledgementInputs,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequest,
  type AcknowledgementRequirements,
  type ProcessingAcknowledgementValue,
} from '../../acknowledgements';
import { SCREENING_KINDS, WIRE_SCREENING_KINDS } from '../live-moderation-modes';

export const SCREENING_SETTINGS_PATH = '/v1/panel/settings/screening';
export const SCREENING_MODELS_PATH = `${SCREENING_SETTINGS_PATH}/models`;
const SCREENING_QUERY_KEY = [SCREENING_SETTINGS_PATH] as const;

export type ScreeningKindId = 'none' | 'moderationApi' | 'guardModel' | 'aiModel';

export interface ScreeningLimitsValue {
  linesPerDay: number;
  tokensPerDay: number;
  concurrentCalls: number;
}

export interface ScreeningManaged {
  kind: boolean;
  apiKey: boolean;
  baseUrl: boolean;
  model: boolean;
}

export interface ScreeningConnectionValue {
  kind: ScreeningKindId;
  hasModerationApiKey: boolean;
  guardBaseUrl: string;
  hasGuardKey: boolean;
  guardModel: string | null;
  aiModel: string | null;
  verifiedAt: string | null;
  resolvedScope: AiResolvedScopeId | null;
}

export interface ScreeningHealthState {
  lastFailure: AiFailureId | null;
  pausedUntil: string | null;
  linesToday: number;
  tokensToday: number;
}

export interface ScreeningSettingsState {
  connection: ScreeningConnectionValue;
  managed: ScreeningManaged;
  readiness: AiReadinessId;
  limits: ScreeningLimitsValue;
  limitsVersion: number;
  health: ScreeningHealthState;
  acknowledgements: ProcessingAcknowledgementValue[];
  acknowledgementRequirements: AcknowledgementRequirements;
  categories: string[];
}

export interface ScreeningConnectionInput {
  kind: ScreeningKindId;
  moderationApiKey?: string;
  guardBaseUrl?: string;
  guardKey?: string;
  guardModel?: string;
  aiModel?: string;
}

export interface ScreeningConnectionSave {
  input: ScreeningConnectionInput;
  acknowledge: AcknowledgementRequest[];
}

export interface ScreeningTestResult {
  success: boolean;
  failure: AiFailureId | null;
  latencyMs: number;
  resolvedScope: AiResolvedScopeId | null;
}

export interface ScreeningSettingsUpdate {
  limitsWrite?: { expectedVersion: number; limits: ScreeningLimitsValue };
  acknowledge?: AcknowledgementRequest[];
}

export type ScreeningSaveErrorId = 'notReady' | 'managedByConfig' | 'limitsInvalid' | 'acknowledgementRequired';

const SAVE_ERROR_CODES: ReadonlyMap<string, ScreeningSaveErrorId> = new Map([
  ['SCREENING_NOT_READY', 'notReady'],
  ['SCREENING_MANAGED_BY_CONFIG', 'managedByConfig'],
  ['SCREENING_LIMITS_INVALID', 'limitsInvalid'],
  ['ACKNOWLEDGEMENT_REQUIRED', 'acknowledgementRequired'],
]);

export const DEFAULT_SCREENING_LIMITS: ScreeningLimitsValue = { linesPerDay: 500_000, tokensPerDay: 5_000_000, concurrentCalls: 2 };

function toLimits(limits: ScreeningLimits | undefined): ScreeningLimitsValue {
  if (!limits) return DEFAULT_SCREENING_LIMITS;
  return { linesPerDay: toNum(limits.linesPerDay), tokensPerDay: toNum(limits.tokensPerDay), concurrentCalls: limits.concurrentCalls };
}

function toHealth(health: ScreeningHealth | undefined): ScreeningHealthState {
  return {
    lastFailure: health ? FAILURES[health.lastFailure] : null,
    pausedUntil: tsToIso(health?.pausedUntil),
    linesToday: toNum(health?.linesToday ?? 0n),
    tokensToday: toNum(health?.tokensToday ?? 0n),
  };
}

function toSettings(response: ScreeningSettingsResponse): ScreeningSettingsState {
  const connection = response.connection;
  return {
    connection: {
      kind: connection ? SCREENING_KINDS[connection.kind] : 'none',
      hasModerationApiKey: connection?.hasModerationApiKey ?? false,
      guardBaseUrl: connection?.guardBaseUrl ?? '',
      hasGuardKey: connection?.hasGuardKey ?? false,
      guardModel: connection?.guardModel ?? null,
      aiModel: connection?.aiModel ?? null,
      verifiedAt: tsToIso(connection?.verifiedAt),
      resolvedScope: connection ? RESOLVED_SCOPES[connection.resolvedScope] : null,
    },
    managed: {
      kind: response.managed?.kind ?? false,
      apiKey: response.managed?.apiKey ?? false,
      baseUrl: response.managed?.baseUrl ?? false,
      model: response.managed?.model ?? false,
    },
    readiness: READINESS[response.readiness],
    limits: toLimits(response.limits),
    limitsVersion: toNum(response.limitsVersion),
    health: toHealth(response.health),
    acknowledgements: toAcknowledgements(response.acknowledgements),
    acknowledgementRequirements: toRequirements(response.acknowledgementRequirements),
    categories: [...response.categories],
  };
}

function toTestResult(response: ScreeningTestResponse): ScreeningTestResult {
  return {
    success: response.success,
    failure: FAILURES[response.failure],
    latencyMs: toNum(response.latencyMs),
    resolvedScope: RESOLVED_SCOPES[response.resolvedScope],
  };
}

function connectionMessage(input: ScreeningConnectionInput, acknowledge: readonly AcknowledgementRequest[] = []): SaveScreeningConnectionRequest {
  return create(SaveScreeningConnectionRequestSchema, {
    kind: WIRE_SCREENING_KINDS[input.kind],
    ...optionalField('moderationApiKey', input.moderationApiKey),
    ...optionalField('guardBaseUrl', input.guardBaseUrl),
    ...optionalField('guardKey', input.guardKey),
    ...optionalField('guardModel', input.guardModel),
    ...optionalField('aiModel', input.aiModel),
    acknowledgements: acknowledgementInputs(acknowledge),
  });
}

export function classifyScreeningSaveFailure(error: unknown): ScreeningSaveErrorId | null {
  return SAVE_ERROR_CODES.get(apiErrorCode(error) ?? '') ?? null;
}

export function useScreeningSettings(enabled: boolean) {
  return useQuery({
    queryKey: SCREENING_QUERY_KEY,
    queryFn: async () => toSettings(await protoFetch(ScreeningSettingsResponseSchema, SCREENING_SETTINGS_PATH)),
    enabled,
    staleTime: 30_000,
    refetchOnWindowFocus: false,
  });
}

function useScreeningMutation<Input>(send: (input: Input) => Promise<ScreeningSettingsResponse>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: Input) => toSettings(await send(input)),
    onSuccess: (state) => {
      queryClient.setQueryData(SCREENING_QUERY_KEY, state);
      void invalidateTargets(queryClient, SETTINGS_TARGETS);
    },
    onError: (error) => {
      if (classifyScreeningSaveFailure(error) === 'managedByConfig' || isConflictError(error)) {
        void queryClient.invalidateQueries({ queryKey: SCREENING_QUERY_KEY });
      }
    },
  });
}

export function useSaveScreeningConnection() {
  return useScreeningMutation(async ({ input, acknowledge }: ScreeningConnectionSave) => protoSend(
    'PUT',
    `${SCREENING_SETTINGS_PATH}/connection`,
    SaveScreeningConnectionRequestSchema,
    connectionMessage(input, acknowledge),
    ScreeningSettingsResponseSchema,
  ));
}

export function useRemoveScreeningConnection() {
  return useScreeningMutation(async () => protoFetch(
    ScreeningSettingsResponseSchema,
    `${SCREENING_SETTINGS_PATH}/connection`,
    { method: 'DELETE' },
  ));
}

export function useUpdateScreeningSettings() {
  return useScreeningMutation(async ({ limitsWrite, acknowledge }: ScreeningSettingsUpdate) => protoSend(
    'PUT',
    SCREENING_SETTINGS_PATH,
    UpdateScreeningSettingsRequestSchema,
    create(UpdateScreeningSettingsRequestSchema, {
      acknowledgements: acknowledgementInputs(acknowledge ?? []),
      ...optionalField('limitsUpdate', limitsWrite && {
        expectedVersion: BigInt(limitsWrite.expectedVersion),
        limits: {
          linesPerDay: BigInt(limitsWrite.limits.linesPerDay),
          tokensPerDay: BigInt(limitsWrite.limits.tokensPerDay),
          concurrentCalls: limitsWrite.limits.concurrentCalls,
        },
      }),
    }),
    ScreeningSettingsResponseSchema,
  ));
}

export function useTestScreeningConnection() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: ScreeningConnectionInput): Promise<ScreeningTestResult> => toTestResult(await protoSend(
      'POST',
      `${SCREENING_SETTINGS_PATH}/test`,
      TestScreeningConnectionRequestSchema,
      create(TestScreeningConnectionRequestSchema, { connection: connectionMessage(input) }),
      ScreeningTestResponseSchema,
    )),
    onSuccess: (result) => {
      if (result.success) {
        void queryClient.invalidateQueries({ queryKey: SCREENING_QUERY_KEY });
      }
    },
  });
}
