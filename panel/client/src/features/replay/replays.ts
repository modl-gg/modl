import { skipToken, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PanelReplayResponseSchema, type PanelReplayResponse } from '@proto/modl/v1/replay_panel_pb.ts';
import { awaitsUpload, PROCESSING_POLL_MS } from '@/features/media/pending-media';
import { protoFetchOrNull } from '@/api/proto-fetch';
import { toNum, zeroAsNull } from '@/api/proto-ui';
import { replayLabelsOf, submitReplayLabels, type ReplayLabelInput } from '@/features/replay/replay-api';

export const REPLAY_COMPLETE_STATUS = 'COMPLETE';
const REPLAY_PENDING_STATUS = 'PENDING';

export interface ReplayMetadata {
  readonly replayId: string;
  readonly mcVersion: string;
  readonly status: string;
  readonly createdAt: number;
  readonly targetName: string;
  readonly labels: readonly ReplayLabelInput[];
  readonly replayUrl: string;
  readonly formatVersion: number | null;
}

function mapReplayMetadata(replay: PanelReplayResponse): ReplayMetadata {
  return {
    replayId: replay.replayId,
    mcVersion: replay.mcVersion,
    status: replay.status,
    createdAt: toNum(replay.createdAt),
    targetName: replay.targetName,
    labels: replayLabelsOf(replay.labels),
    replayUrl: replay.replayUrl,
    formatVersion: zeroAsNull(replay.formatVersion),
  };
}

export function replayMetadataQueryKey(replayId: string) {
  return ['/v1/panel/replays', replayId] as const;
}

function isUploading(replay: ReplayMetadata | null | undefined): boolean {
  return replay?.status === REPLAY_PENDING_STATUS
    && awaitsUpload({ status: 'pending', capturedAt: replay.createdAt }, Date.now());
}

export function useReplayMetadata(replayId: string) {
  return useQuery({
    queryKey: replayMetadataQueryKey(replayId),
    queryFn: replayId === ''
      ? skipToken
      : async () => {
        const replay = await protoFetchOrNull(PanelReplayResponseSchema, `/v1/panel/replays/${encodeURIComponent(replayId)}`);
        return replay === null ? null : mapReplayMetadata(replay);
      },
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: 0,
    refetchInterval: (query) => (isUploading(query.state.data) ? PROCESSING_POLL_MS : false),
  });
}

export function useSubmitReplayLabels(replayId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (labels: readonly ReplayLabelInput[]) => submitReplayLabels(replayId, labels),
    onSuccess: (_result, labels) => {
      queryClient.setQueryData<ReplayMetadata | null>(replayMetadataQueryKey(replayId), (current) => (current ? { ...current, labels } : current));
    },
  });
}
