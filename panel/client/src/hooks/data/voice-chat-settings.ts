import { create } from '@bufbuild/protobuf';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { VoiceMutesMode } from '@proto/modl/v1/voice_pb.ts';
import {
  UpdateVoiceChatSettingsRequestSchema,
  VoiceChatSettingsEnvelopeSchema,
  type VoiceChatSettingsEnvelope,
} from '@proto/modl/v1/voice_panel_pb.ts';
import { ApiHttpError, isConflictError } from '@/lib/http-error';
import { protoFetch, protoSend } from '@/lib/proto-fetch';
import { toNum } from '@/lib/proto-ui';
import type { SettingsWrite } from './settings';
import type { QueryGate } from './query-gate';

const VOICE_CHAT_SETTINGS_PATH = '/v1/panel/settings/voice-chat';
const HTTP_FORBIDDEN = 403;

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

export function useVoiceChatSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [VOICE_CHAT_SETTINGS_PATH],
    enabled,
    queryFn: async () => versionedOf(await protoFetch(VoiceChatSettingsEnvelopeSchema, VOICE_CHAT_SETTINGS_PATH)),
    refetchOnWindowFocus: false,
  });
}

export function useSaveVoiceChatPolicy() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ expectedVersion, value }: SettingsWrite<VoiceChatPolicy>): Promise<VersionedVoiceChatPolicy | null> => versionedOf(await protoSend(
      'PUT',
      VOICE_CHAT_SETTINGS_PATH,
      UpdateVoiceChatSettingsRequestSchema,
      create(UpdateVoiceChatSettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), voiceMutes: voiceMutesModeOf(value) }),
      VoiceChatSettingsEnvelopeSchema,
    )),
    onSuccess: (saved) => {
      queryClient.setQueryData([VOICE_CHAT_SETTINGS_PATH], saved);
    },
    onError: async (error) => {
      if (isConflictError(error) || (error instanceof ApiHttpError && error.status === HTTP_FORBIDDEN)) {
        await queryClient.invalidateQueries({ queryKey: [VOICE_CHAT_SETTINGS_PATH] });
      }
    },
  });
}
