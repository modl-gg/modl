import { create } from '@bufbuild/protobuf';
import { VoiceContextPolicy, VoiceMutesMode } from '@proto/modl/v1/voice_pb.ts';
import { UpdateVoiceChatSettingsRequestSchema, type UpdateVoiceChatSettingsRequest } from '@proto/modl/v1/voice_panel_pb.ts';
import { acknowledgementInputs, acknowledgementRequest } from '@/features/settings/moderation/acknowledgements';
import type { VoiceChatPolicy, VoiceChatWrite, VoiceContextChoice } from '@/features/settings/moderation/voice-chat/voice-chat-settings';
import { sameValue } from '../../save/settings-save-model.ts';

const WIRE_CONTEXT: Readonly<Record<VoiceContextChoice, VoiceContextPolicy>> = {
  targetOnly: VoiceContextPolicy.TARGET_ONLY,
  targetAndConversation: VoiceContextPolicy.TARGET_AND_CONVERSATION,
};

function policyFields(policy: VoiceChatPolicy) {
  return {
    voiceMutes: policy.enforceVoiceMutes ? VoiceMutesMode.ENFORCE : VoiceMutesMode.OFF,
    memoryShareMb: policy.memoryShareMb,
    clipSeconds: policy.clipSeconds,
  };
}

function dataFlowFields({ acknowledgeEvidence, base, value: { flow } }: VoiceChatWrite) {
  return {
    evidenceEnabled: flow.evidenceEnabled,
    bufferEveryone: flow.bufferEveryone,
    windowSeconds: flow.windowSeconds,
    contextSpeakers: WIRE_CONTEXT[flow.contextSpeakers],
    maxContextSpeakers: flow.maxContextSpeakers,
    privacyContact: flow.privacyContact.trim(),
    acknowledgements: acknowledgeEvidence ? acknowledgementInputs([acknowledgementRequest(base.requirements, 'voiceEvidence')]) : [],
  };
}

export function voiceSaveChangesDataFlow({ acknowledgeEvidence, base, value }: VoiceChatWrite): boolean {
  return acknowledgeEvidence || !sameValue(value.flow, base.value.flow);
}

export function voiceSaveRequest(write: VoiceChatWrite): UpdateVoiceChatSettingsRequest {
  return create(UpdateVoiceChatSettingsRequestSchema, {
    expectedVersion: BigInt(write.base.version),
    ...policyFields(write.value.policy),
    ...(voiceSaveChangesDataFlow(write) ? dataFlowFields(write) : {}),
  });
}
