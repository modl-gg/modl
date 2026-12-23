import { create } from '@bufbuild/protobuf';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { MediaKind } from '@proto/modl/v1/media_pb.ts';
import {
  CreateMediaShareRequestSchema,
  CreateMediaShareResponseSchema,
  MediaShareExpiry,
  MediaSharesResponseSchema,
  type MediaShare as MediaShareMessage,
  type MediaSharesResponse,
} from '@proto/modl/v1/media_panel_pb.ts';
import { protoFetch, protoSend } from '@/lib/proto-fetch';
import { toNum, tsToDate } from '@/lib/proto-ui';

export type MediaKindId = 'replay' | 'voice';

const MEDIA_KIND_IDS: readonly string[] = ['replay', 'voice'] satisfies readonly MediaKindId[];

export function isMediaKindId(value: string): value is MediaKindId {
  return MEDIA_KIND_IDS.includes(value);
}

export const SHARE_EXPIRY_CHOICES = ['one-day', 'seven-days', 'thirty-days', 'never'] as const;

export type ShareExpiryChoice = (typeof SHARE_EXPIRY_CHOICES)[number];

export const DEFAULT_SHARE_EXPIRY: ShareExpiryChoice = 'seven-days';

const EXPIRY_VALUES: Readonly<Record<ShareExpiryChoice, MediaShareExpiry>> = {
  'one-day': MediaShareExpiry.ONE_DAY,
  'seven-days': MediaShareExpiry.SEVEN_DAYS,
  'thirty-days': MediaShareExpiry.THIRTY_DAYS,
  never: MediaShareExpiry.NEVER,
};

const WIRE_KINDS: Readonly<Record<MediaKindId, MediaKind>> = {
  replay: MediaKind.REPLAY,
  voice: MediaKind.VOICE,
};

const COLLECTION_PATHS: Readonly<Record<MediaKindId, string>> = {
  replay: '/v1/panel/replays',
  voice: '/v1/panel/voice-clips',
};


export interface MediaShare {
  readonly id: string;
  readonly createdBy: string;
  readonly createdAt: number;
  readonly expiresAt: number | null;
  readonly revokedAt: number | null;
  readonly viewCount: number;
  readonly lastViewedAt: number | null;
}

export interface MediaShareListing {
  readonly shares: readonly MediaShare[];
  readonly expiries: readonly ShareExpiryChoice[];
}

export interface CreatedMediaShare {
  readonly share: MediaShare;
  readonly url: string;
}

export function epochOf(timestamp: Parameters<typeof tsToDate>[0]): number | null {
  return tsToDate(timestamp)?.getTime() ?? null;
}

function shareOf(share: MediaShareMessage): MediaShare {
  return {
    id: share.id,
    createdBy: share.createdBy,
    createdAt: epochOf(share.createdAt) ?? 0,
    expiresAt: epochOf(share.expiresAt),
    revokedAt: epochOf(share.revokedAt),
    viewCount: toNum(share.viewCount),
    lastViewedAt: epochOf(share.lastViewedAt),
  };
}

function listingOf(response: MediaSharesResponse): MediaShareListing {
  const offered = new Set(response.expiries);
  return {
    shares: response.shares.map(shareOf),
    expiries: SHARE_EXPIRY_CHOICES.filter((choice) => offered.has(EXPIRY_VALUES[choice])),
  };
}

function sharesPath(kind: MediaKindId, mediaId: string): string {
  return `${COLLECTION_PATHS[kind]}/${encodeURIComponent(mediaId)}/shares`;
}

function sharesQueryKey(kind: MediaKindId, mediaId: string) {
  return [COLLECTION_PATHS[kind], mediaId, 'shares'] as const;
}

export function useMediaShares(kind: MediaKindId, mediaId: string) {
  return useQuery({
    queryKey: sharesQueryKey(kind, mediaId),
    queryFn: async () => listingOf(await protoFetch(MediaSharesResponseSchema, sharesPath(kind, mediaId))),
    retry: false,
    refetchOnWindowFocus: false,
  });
}

export function useCreateMediaShare(kind: MediaKindId, mediaId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (expiry: ShareExpiryChoice): Promise<CreatedMediaShare> => {
      const created = await protoSend(
        'POST',
        sharesPath(kind, mediaId),
        CreateMediaShareRequestSchema,
        create(CreateMediaShareRequestSchema, { kind: WIRE_KINDS[kind], expiry: EXPIRY_VALUES[expiry] }),
        CreateMediaShareResponseSchema,
        { rateLimitFeedback: 'caller' },
      );
      if (created.share === undefined) throw new Error('The share response carried no share');
      return { share: shareOf(created.share), url: created.url };
    },
    onSuccess: (created) => {
      queryClient.setQueryData<MediaShareListing>(sharesQueryKey(kind, mediaId),
        (current) => current && { ...current, shares: [created.share, ...current.shares] });
      void queryClient.invalidateQueries({ queryKey: sharesQueryKey(kind, mediaId) });
    },
  });
}

export function useRevokeMediaShare(kind: MediaKindId, mediaId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (shareId: string): Promise<MediaShareListing> => listingOf(await protoFetch(
      MediaSharesResponseSchema,
      `${sharesPath(kind, mediaId)}/${encodeURIComponent(shareId)}`,
      { method: 'DELETE' },
    )),
    onSuccess: (listing) => {
      queryClient.setQueryData(sharesQueryKey(kind, mediaId), listing);
    },
    onError: () => {
      void queryClient.invalidateQueries({ queryKey: sharesQueryKey(kind, mediaId) });
    },
  });
}
