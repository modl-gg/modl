import { create } from '@bufbuild/protobuf';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  SetVoiceExemptRequestSchema,
  VoiceDataExportResponseSchema,
  VoiceDataPurgeResponseSchema,
  VoiceDataRequestSchema,
  VoiceExemptResponseSchema,
} from '@proto/modl/v1/voice_panel_pb.ts';
import { apiFetch } from '@/api/api-fetch';
import { httpErrorOf } from '@/api/http-error';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import type { QueryGate } from '@/api/query-gate';

export interface VoiceDataPurge {
  readonly deletedClips: number;
  readonly rewrittenClips: number;
  readonly preservedClips: number;
  readonly failedClips: number;
}

function voiceDataPath(playerUuid: string): string {
  return `/v1/panel/players/${encodeURIComponent(playerUuid)}`;
}

function exemptQueryKey(playerUuid: string) {
  return [voiceDataPath(playerUuid), 'voice-exempt'] as const;
}

export function useVoiceExempt(playerUuid: string, { enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: exemptQueryKey(playerUuid),
    queryFn: async () => (await protoFetch(VoiceExemptResponseSchema, `${voiceDataPath(playerUuid)}/voice-exempt`)).exempt,
    enabled,
    refetchOnWindowFocus: false,
  });
}

export function useSetVoiceExempt(playerUuid: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ exempt, reason }: { exempt: boolean; reason: string }) => (await protoSend(
      'PUT',
      `${voiceDataPath(playerUuid)}/voice-exempt`,
      SetVoiceExemptRequestSchema,
      create(SetVoiceExemptRequestSchema, { exempt, reason }),
      VoiceExemptResponseSchema,
    )).exempt,
    onSuccess: (exempt) => {
      queryClient.setQueryData(exemptQueryKey(playerUuid), exempt);
    },
  });
}

async function downloadArchive(archiveUrl: string): Promise<Blob> {
  const response = await apiFetch(archiveUrl);
  if (!response.ok) throw await httpErrorOf(response);
  return response.blob();
}

export function useExportVoiceData(playerUuid: string) {
  return useMutation({
    mutationFn: async (reason: string): Promise<Blob> => {
      const exported = await protoSend(
        'POST',
        `${voiceDataPath(playerUuid)}/voice-data/export`,
        VoiceDataRequestSchema,
        create(VoiceDataRequestSchema, { reason }),
        VoiceDataExportResponseSchema,
      );
      return downloadArchive(exported.archiveUrl);
    },
  });
}

export function usePurgeVoiceData(playerUuid: string) {
  return useMutation({
    mutationFn: async (reason: string): Promise<VoiceDataPurge> => {
      const purged = await protoSend(
        'POST',
        `${voiceDataPath(playerUuid)}/voice-data/purge`,
        VoiceDataRequestSchema,
        create(VoiceDataRequestSchema, { reason }),
        VoiceDataPurgeResponseSchema,
      );
      return {
        deletedClips: purged.deletedClips,
        rewrittenClips: purged.rewrittenClips,
        preservedClips: purged.preservedClips,
        failedClips: purged.failedClips,
      };
    },
  });
}
