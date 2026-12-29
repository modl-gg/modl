import { useQuery } from '@tanstack/react-query';
import { SharedReplayResponseSchema } from '@proto/modl/v1/replay_panel_pb.ts';
import { protoFetchOrNull } from '@/api/proto-fetch';
import { zeroAsNull } from '@/api/proto-ui';
import { epochOf } from '@/features/media/media-shares';

export interface SharedReplay {
  readonly targetName: string;
  readonly mcVersion: string;
  readonly createdAt: number | null;
  readonly fileUrl: string;
  readonly formatVersion: number | null;
}

export function useSharedReplay(token: string) {
  return useQuery({
    queryKey: ['/v1/public/replays/shared', token],
    queryFn: async (): Promise<SharedReplay | null> => {
      const shared = await protoFetchOrNull(SharedReplayResponseSchema, `/v1/public/replays/shared/${encodeURIComponent(token)}`);
      if (shared === null) return null;
      return {
        targetName: shared.targetName,
        mcVersion: shared.mcVersion,
        createdAt: epochOf(shared.createdAt),
        fileUrl: shared.fileUrl,
        formatVersion: zeroAsNull(shared.formatVersion),
      };
    },
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: Infinity,
  });
}
