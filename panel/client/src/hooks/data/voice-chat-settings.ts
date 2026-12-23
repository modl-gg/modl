import { create } from '@bufbuild/protobuf';
import { queryOptions, useQuery } from '@tanstack/react-query';
import { VoiceMutesMode } from '@proto/modl/v1/voice_pb.ts';
import {
  UpdateVoiceChatSettingsRequestSchema,
  VoiceChatSettingsEnvelopeSchema,
  type VoiceChatSettingsEnvelope,
} from '@proto/modl/v1/voice_panel_pb.ts';
import { protoFetch, protoSend } from '@/lib/proto-fetch';
import { toNum } from '@/lib/proto-ui';
import { useVersionedSettingsSave, type SettingsWrite } from './settings';
import type { QueryGate } from './query-gate';

const VOICE_CHAT_SETTINGS_PATH = '/v1/panel/settings/voice-chat';

export interface VoiceChatPolicy {
  enforceVoiceMutes: boolean;
}

export interface VersionedVoiceChatPolicy {
  value: VoiceChatPolicy;
  version: number;
}

function versionedOf(envelope: VoiceChatSettingsEnvelope): VersionedVoiceChatPolicy | null {
  const data = envelope.data;
  if (data === undefined) return null;
  return {
    value: { enforceVoiceMutes: data.voiceMutes !== VoiceMutesMode.OFF },
    version: envelope.meta === undefined ? 0 : toNum(envelope.meta.version),
  };
}

function voiceMutesModeOf(policy: VoiceChatPolicy): VoiceMutesMode {
  return policy.enforceVoiceMutes ? VoiceMutesMode.ENFORCE : VoiceMutesMode.OFF;
}

const voiceChatSettingsQuery = () => queryOptions({
  queryKey: [VOICE_CHAT_SETTINGS_PATH],
  queryFn: async () => versionedOf(await protoFetch(VoiceChatSettingsEnvelopeSchema, VOICE_CHAT_SETTINGS_PATH)),
  refetchOnWindowFocus: false,
});

export function useVoiceChatSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...voiceChatSettingsQuery(), enabled });
}

export function useSaveVoiceChatPolicy() {
  return useVersionedSettingsSave(voiceChatSettingsQuery().queryKey, async ({ expectedVersion, value }: SettingsWrite<VoiceChatPolicy>) => versionedOf(await protoSend(
    'PUT',
    VOICE_CHAT_SETTINGS_PATH,
    UpdateVoiceChatSettingsRequestSchema,
    create(UpdateVoiceChatSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), voiceMutes: voiceMutesModeOf(value) }),
    VoiceChatSettingsEnvelopeSchema,
  )), { cached: (saved) => saved });
}
