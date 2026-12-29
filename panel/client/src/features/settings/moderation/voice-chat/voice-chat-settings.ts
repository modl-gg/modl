import { queryOptions, useQuery } from '@tanstack/react-query';
import { VoiceContextPolicy, VoiceMutesMode } from '@proto/modl/v1/voice_pb.ts';
import {
  UpdateVoiceChatSettingsRequestSchema,
  VoiceChatSettingsEnvelopeSchema,
  type VoiceChatSettingsEnvelope,
} from '@proto/modl/v1/voice_panel_pb.ts';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { tsToIso } from '@/api/proto-ui';
import { voiceSaveChangesDataFlow, voiceSaveRequest } from '@/features/settings/moderation/voice-chat/voice-chat-save';
import {
  holdsAcknowledgement,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequirements,
  type ProcessingAcknowledgementValue,
} from '../acknowledgements';
import type { QueryGate } from '@/api/query-gate';
import { requiredSettingsData, settingsVersion } from '../../save/settings-envelope';
import { useVersionedSettingsSave } from '../../save/versioned-settings';

const VOICE_CHAT_SETTINGS_PATH = '/v1/panel/settings/voice-chat';
const VOICE_CHAT_DATA_FLOW_PATH = `${VOICE_CHAT_SETTINGS_PATH}/data-flow`;

export type VoiceContextChoice = 'targetOnly' | 'targetAndConversation';

export const VOICE_CONTEXT_CHOICES: readonly VoiceContextChoice[] = ['targetOnly', 'targetAndConversation'];

export interface VoiceChatPolicy {
  enforceVoiceMutes: boolean;
  memoryShareMb: number;
  clipSeconds: number;
}

export interface VoiceEvidenceFlow {
  evidenceEnabled: boolean;
  bufferEveryone: boolean;
  windowSeconds: number;
  contextSpeakers: VoiceContextChoice;
  maxContextSpeakers: number;
  privacyContact: string;
}

export interface VoiceChatValue {
  policy: VoiceChatPolicy;
  flow: VoiceEvidenceFlow;
}

export interface VersionedVoiceChatSettings {
  value: VoiceChatValue;
  version: number;
  evidenceChoiceMadeAt: string | null;
  acknowledgements: readonly ProcessingAcknowledgementValue[];
  requirements: AcknowledgementRequirements;
}

export interface VoiceChatWrite {
  value: VoiceChatValue;
  base: VersionedVoiceChatSettings;
  acknowledgeEvidence: boolean;
}

const CONTEXT_CHOICES: Readonly<Record<VoiceContextPolicy, VoiceContextChoice>> = {
  [VoiceContextPolicy.UNSPECIFIED]: 'targetAndConversation',
  [VoiceContextPolicy.TARGET_ONLY]: 'targetOnly',
  [VoiceContextPolicy.TARGET_AND_CONVERSATION]: 'targetAndConversation',
};

function versionedOf(envelope: VoiceChatSettingsEnvelope): VersionedVoiceChatSettings {
  const data = requiredSettingsData(envelope);
  return {
    value: {
      policy: {
        enforceVoiceMutes: data.voiceMutes !== VoiceMutesMode.OFF,
        memoryShareMb: data.memoryShareMb,
        clipSeconds: data.clipSeconds,
      },
      flow: {
        evidenceEnabled: data.evidenceEnabled,
        bufferEveryone: data.bufferEveryone,
        windowSeconds: data.windowSeconds,
        contextSpeakers: CONTEXT_CHOICES[data.contextSpeakers],
        maxContextSpeakers: data.maxContextSpeakers,
        privacyContact: data.privacyContact,
      },
    },
    version: settingsVersion(envelope.meta),
    evidenceChoiceMadeAt: tsToIso(envelope.evidenceChoiceMadeAt),
    acknowledgements: toAcknowledgements(envelope.acknowledgements),
    requirements: toRequirements(envelope.acknowledgementRequirements),
  };
}

export function evidenceAcknowledged(settings: VersionedVoiceChatSettings): boolean {
  return holdsAcknowledgement(settings.acknowledgements, settings.requirements, 'voiceEvidence', null);
}

const voiceChatSettingsQuery = queryOptions({
  queryKey: [VOICE_CHAT_SETTINGS_PATH],
  queryFn: async () => versionedOf(await protoFetch(VoiceChatSettingsEnvelopeSchema, VOICE_CHAT_SETTINGS_PATH)),
  refetchOnWindowFocus: false,
});

export function useVoiceChatSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...voiceChatSettingsQuery, enabled });
}

export function useSaveVoiceChatSettings() {
  return useVersionedSettingsSave(voiceChatSettingsQuery.queryKey, async (write: VoiceChatWrite) => versionedOf(await protoSend(
    'PUT',
    voiceSaveChangesDataFlow(write) ? VOICE_CHAT_DATA_FLOW_PATH : VOICE_CHAT_SETTINGS_PATH,
    UpdateVoiceChatSettingsRequestSchema,
    voiceSaveRequest(write),
    VoiceChatSettingsEnvelopeSchema,
  )));
}
