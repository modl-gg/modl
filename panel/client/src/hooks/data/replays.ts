import { skipToken, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PanelReplayResponseSchema, type PanelReplayResponse } from '@proto/modl/v1/replay_panel_pb.ts';
import { apiErrorCode } from '@/lib/http-error';
import { protoFetchOrNull } from '@/lib/proto-fetch';
import { toNum, zeroAsNull } from '@/lib/proto-ui';
import { submitReplayLabels, type ReplayLabelInput } from '@/lib/replay-api';

export const REPLAY_COMPLETE_STATUS = 'COMPLETE';
export const REPLAY_PENDING_STATUS = 'PENDING';
const REPLAY_ALREADY_LABELED_CODE = 'REPLAY_ALREADY_LABELED';
const PROCESSING_POLL_MS = 5_000;

export function isReplayAlreadyLabeledError(error: unknown): boolean {
  return apiErrorCode(error) === REPLAY_ALREADY_LABELED_CODE;
}

export interface ReplayMetadata {
  readonly replayId: string;
  readonly mcVersion: string;
  readonly status: string;
  readonly createdAt: number;
  readonly targetName: string;
  readonly labeled: boolean;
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
    labeled: replay.labeled,
    replayUrl: replay.replayUrl,
    formatVersion: zeroAsNull(replay.formatVersion),
  };
}

export function replayMetadataQueryKey(replayId: string) {
  return ['/v1/panel/replays', replayId] as const;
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
    refetchInterval: (query) => {
      const replay = query.state.data;
      return replay?.status === REPLAY_PENDING_STATUS ? PROCESSING_POLL_MS : false;
    },
  });
}

export function useSubmitReplayLabels(replayId: string) {
  const queryClient = useQueryClient();
  const markLabeled = () => {
    queryClient.setQueryData<ReplayMetadata | null>(replayMetadataQueryKey(replayId), (current) => (current ? { ...current, labeled: true } : current));
  };
  return useMutation({
    mutationFn: async (labels: readonly ReplayLabelInput[]) => submitReplayLabels(replayId, labels),
    onSuccess: markLabeled,
    onError: (error) => {
      if (isReplayAlreadyLabeledError(error)) markLabeled();
    },
  });
}
