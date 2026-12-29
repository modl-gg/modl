import { queryOptions, useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  AIModerationSettingsSchema,
  ReportTranscriptionMode,
  UpdateAIModerationSettingsRequestSchema,
  type AIModerationSettings,
} from '@proto/modl/v1/settings_pb.ts';
import { aiModerationSave } from '@/features/settings/tickets/ai-moderation/ai-moderation-save';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';
import {
  acknowledgementInputs,
  acknowledgementRequest,
  holdsAcknowledgement,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequirements,
} from '../../moderation/acknowledgements';
import type { QueryGate } from '@/api/query-gate';
import { SETTINGS_STALE_MS, useVersionedSettingsSave, type VersionedSettings } from '../../save/versioned-settings';

const AI_MODERATION_PATH = '/v1/panel/settings/ai-moderation';
const AI_MODERATION_DATA_FLOW_PATH = `${AI_MODERATION_PATH}/data-flow`;

export interface AiPunishmentConfig {
  id: string;
  name: string;
  aiDescription: string;
  enabled: boolean;
}

export type ReportTranscriptionModeId = 'off' | 'onOpen' | 'auto';

export const REPORT_TRANSCRIPTION_MODES: readonly ReportTranscriptionModeId[] = ['off', 'onOpen', 'auto'];

export interface AiVoiceReportsConfig {
  reportTranscription: ReportTranscriptionModeId;
  analyzeVoiceReports: boolean;
  allowAutomatedActionsFromVoice: boolean;
}

export interface AiModerationConfig {
  enableAIReview: boolean;
  enableAutomatedActions: boolean;
  aiPunishmentConfigs: Record<string, AiPunishmentConfig>;
  voice: AiVoiceReportsConfig;
  acknowledgeReportTranscription: boolean;
}

export interface AiVoiceReadiness {
  transcriptionReady: boolean;
  voiceAnalysisReady: boolean;
  voiceActionsSupported: boolean;
  reportTranscriptionAcknowledged: boolean;
  acknowledgementRequirements: AcknowledgementRequirements;
}

export interface VersionedAiModeration extends VersionedSettings<AiModerationConfig> {
  readiness: AiVoiceReadiness;
}

const TRANSCRIPTION_MODES: Readonly<Record<ReportTranscriptionMode, ReportTranscriptionModeId>> = {
  [ReportTranscriptionMode.UNSPECIFIED]: 'off',
  [ReportTranscriptionMode.OFF]: 'off',
  [ReportTranscriptionMode.ON_OPEN]: 'onOpen',
  [ReportTranscriptionMode.AUTO]: 'auto',
};

const WIRE_TRANSCRIPTION_MODES: Readonly<Record<ReportTranscriptionModeId, ReportTranscriptionMode>> = {
  off: ReportTranscriptionMode.OFF,
  onOpen: ReportTranscriptionMode.ON_OPEN,
  auto: ReportTranscriptionMode.AUTO,
};

function toAiModerationConfig(settings: AIModerationSettings): AiModerationConfig {
  return {
    enableAIReview: settings.enableAiReview,
    enableAutomatedActions: settings.enableAutomatedActions,
    aiPunishmentConfigs: Object.fromEntries(Object.entries(settings.aiPunishmentConfigs).map(([key, config]) => [
      key,
      { id: config.id, name: config.name, aiDescription: config.aiDescription, enabled: config.enabled },
    ])),
    voice: {
      reportTranscription: TRANSCRIPTION_MODES[settings.reportTranscription],
      analyzeVoiceReports: settings.analyzeVoiceReports,
      allowAutomatedActionsFromVoice: settings.allowAutomatedActionsFromVoice,
    },
    acknowledgeReportTranscription: false,
  };
}

function toVersionedAiModeration(settings: AIModerationSettings): VersionedAiModeration {
  const acknowledgementRequirements = toRequirements(settings.acknowledgementRequirements);
  return {
    value: toAiModerationConfig(settings),
    version: toNum(settings.version),
    readiness: {
      transcriptionReady: settings.transcriptionReady,
      voiceAnalysisReady: settings.voiceAnalysisReady,
      voiceActionsSupported: settings.voiceActionsSupported,
      reportTranscriptionAcknowledged: holdsAcknowledgement(toAcknowledgements(settings.acknowledgements), acknowledgementRequirements,
        'reportTranscription', null),
      acknowledgementRequirements,
    },
  };
}

const aiModerationQuery = queryOptions({
  queryKey: [AI_MODERATION_PATH],
  queryFn: async () => toVersionedAiModeration(await protoFetch(AIModerationSettingsSchema, AI_MODERATION_PATH)),
  staleTime: SETTINGS_STALE_MS,
  refetchOnWindowFocus: false,
});

export function useAiModerationSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...aiModerationQuery, enabled });
}

async function patchAiModerationPolicy(base: VersionedAiModeration, value: AiModerationConfig): Promise<VersionedAiModeration> {
  return toVersionedAiModeration(await protoSend(
    'PATCH',
    AI_MODERATION_PATH,
    UpdateAIModerationSettingsRequestSchema,
    create(UpdateAIModerationSettingsRequestSchema, {
      expectedVersion: BigInt(base.version),
      enableAiReview: value.enableAIReview,
      enableAutomatedActions: value.enableAutomatedActions,
      aiPunishmentConfigsUpdate: { configs: value.aiPunishmentConfigs },
      allowAutomatedActionsFromVoice: value.voice.allowAutomatedActionsFromVoice,
    }),
    AIModerationSettingsSchema,
  ));
}

async function patchAiModerationDataFlow(base: VersionedAiModeration, value: AiModerationConfig): Promise<VersionedAiModeration> {
  const acknowledgements = value.acknowledgeReportTranscription
    ? acknowledgementInputs([acknowledgementRequest(base.readiness.acknowledgementRequirements, 'reportTranscription')])
    : [];
  return toVersionedAiModeration(await protoSend(
    'PATCH',
    AI_MODERATION_DATA_FLOW_PATH,
    UpdateAIModerationSettingsRequestSchema,
    create(UpdateAIModerationSettingsRequestSchema, {
      expectedVersion: BigInt(base.version),
      reportTranscription: WIRE_TRANSCRIPTION_MODES[value.voice.reportTranscription],
      analyzeVoiceReports: value.voice.analyzeVoiceReports,
      acknowledgements,
    }),
    AIModerationSettingsSchema,
  ));
}

export interface AiModerationWrite {
  base: VersionedAiModeration;
  value: AiModerationConfig;
}

const saveAiModeration = aiModerationSave({ dataFlow: patchAiModerationDataFlow, policy: patchAiModerationPolicy });

export function useSaveAiModerationSettings() {
  return useVersionedSettingsSave(aiModerationQuery.queryKey, async ({ base, value }: AiModerationWrite, commit) => saveAiModeration(base, value, commit));
}
