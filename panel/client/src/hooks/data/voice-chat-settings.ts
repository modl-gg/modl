import { create } from '@bufbuild/protobuf';
import { queryOptions, useQuery } from '@tanstack/react-query';
import { VoiceContextPolicy, VoiceMutesMode } from '@proto/modl/v1/voice_pb.ts';
import {
  UpdateVoiceChatSettingsRequestSchema,
  VoiceChatSettingsEnvelopeSchema,
  type UpdateVoiceChatSettingsRequest,
  type VoiceChatSettingsEnvelope,
} from '@proto/modl/v1/voice_panel_pb.ts';
import type { MessageInitShape } from '@bufbuild/protobuf';
import { protoFetch, protoSend } from '@/lib/proto-fetch';
import { toNum, tsToIso } from '@/lib/proto-ui';
import {
  acknowledgementInputs,
  acknowledgementRequest,
  holdsAcknowledgement,
  toAcknowledgements,
  toRequirements,
  type AcknowledgementRequest,
  type AcknowledgementRequirements,
  type ProcessingAcknowledgementValue,
} from './acknowledgements';
import { useVersionedSettingsSave, type SettingsWrite } from './settings';
import type { QueryGate } from './query-gate';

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

const WIRE_CONTEXT: Readonly<Record<VoiceContextChoice, VoiceContextPolicy>> = {
  targetOnly: VoiceContextPolicy.TARGET_ONLY,
  targetAndConversation: VoiceContextPolicy.TARGET_AND_CONVERSATION,
};

function versionedOf(envelope: VoiceChatSettingsEnvelope): VersionedVoiceChatSettings | null {
  const data = envelope.data;
  if (data === undefined) return null;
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
    version: envelope.meta === undefined ? 0 : toNum(envelope.meta.version),
    evidenceChoiceMadeAt: tsToIso(envelope.evidenceChoiceMadeAt),
    acknowledgements: toAcknowledgements(envelope.acknowledgements),
    requirements: toRequirements(envelope.acknowledgementRequirements),
  };
}

export function evidenceAcknowledged(settings: VersionedVoiceChatSettings): boolean {
  return holdsAcknowledgement(settings.acknowledgements, settings.requirements, 'voiceEvidence', null);
}

function sameFlow(left: VoiceEvidenceFlow, right: VoiceEvidenceFlow): boolean {
  return left.evidenceEnabled === right.evidenceEnabled && left.bufferEveryone === right.bufferEveryone
    && left.windowSeconds === right.windowSeconds && left.contextSpeakers === right.contextSpeakers
    && left.maxContextSpeakers === right.maxContextSpeakers && left.privacyContact === right.privacyContact;
}

type UpdateInit = MessageInitShape<typeof UpdateVoiceChatSettingsRequestSchema>;

function policyFields(policy: VoiceChatPolicy) {
  return {
    voiceMutes: policy.enforceVoiceMutes ? VoiceMutesMode.ENFORCE : VoiceMutesMode.OFF,
    memoryShareMb: policy.memoryShareMb,
    clipSeconds: policy.clipSeconds,
  };
}

function flowFields(flow: VoiceEvidenceFlow, acknowledgements: readonly AcknowledgementRequest[]) {
  return {
    evidenceEnabled: flow.evidenceEnabled,
    bufferEveryone: flow.bufferEveryone,
    windowSeconds: flow.windowSeconds,
    contextSpeakers: WIRE_CONTEXT[flow.contextSpeakers],
    maxContextSpeakers: flow.maxContextSpeakers,
    privacyContact: flow.privacyContact.trim(),
    acknowledgements: acknowledgementInputs(acknowledgements),
  };
}

async function saveVoiceChat({ value, base, acknowledgeEvidence }: VoiceChatWrite): Promise<VersionedVoiceChatSettings | null> {
  const policy = { expectedVersion: BigInt(base.version), ...policyFields(value.policy) };
  if (!acknowledgeEvidence && sameFlow(value.flow, base.value.flow)) {
    return put(VOICE_CHAT_SETTINGS_PATH, policy);
  }
  const acknowledgements = acknowledgeEvidence ? [acknowledgementRequest(base.requirements, 'voiceEvidence')] : [];
  return put(VOICE_CHAT_DATA_FLOW_PATH, { ...policy, ...flowFields(value.flow, acknowledgements) });
}

async function put(path: string, init: UpdateInit): Promise<VersionedVoiceChatSettings | null> {
  const request: UpdateVoiceChatSettingsRequest = create(UpdateVoiceChatSettingsRequestSchema, init);
  return versionedOf(await protoSend('PUT', path, UpdateVoiceChatSettingsRequestSchema, request, VoiceChatSettingsEnvelopeSchema));
}

const voiceChatSettingsQuery = () => queryOptions({
  queryKey: [VOICE_CHAT_SETTINGS_PATH],
  queryFn: async () => versionedOf(await protoFetch(VoiceChatSettingsEnvelopeSchema, VOICE_CHAT_SETTINGS_PATH)),
  refetchOnWindowFocus: false,
});

export function useVoiceChatSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...voiceChatSettingsQuery(), enabled });
}

export function useSaveVoiceChatSettings() {
  return useVersionedSettingsSave(voiceChatSettingsQuery().queryKey, async ({ value }: SettingsWrite<VoiceChatWrite>) => saveVoiceChat(value),
    { cached: (saved) => saved });
}
