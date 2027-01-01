import { useCallback, useEffect } from 'react';
import { noop, queryOptions, useQuery, useMutation } from '@tanstack/react-query';
import { create, type JsonObject } from '@bufbuild/protobuf';
import { z } from '@/lib/zod';
import { queryClient } from '@/api/query-client';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { protoFetch, protoFetchOrNull, protoSend } from '@/api/proto-fetch';
import { SimpleResponseSchema } from '@proto/modl/v1/common_pb.ts';
import { toNum } from '@/api/proto-ui';
import { mapPunishment } from '@/features/punishment/punishment-mapping';
import {
  PANEL_PLAYERS_PATH,
  laterNotesKey,
  laterPunishmentsKey,
  linkedAccountSearchQueryKey,
  linkedPlayersQueryKey,
  playerQueryKey,
  playerReplaysQueryKey,
} from './player-query-keys';
import { useLaterRecords } from './later-records';
import {
  CreatePlayerNoteRequestSchema,
  VpnStatus,
  type IPEntry,
} from '@proto/modl/v1/player_pb.ts';
import {
  PlayerDetailResponseSchema,
  PanelLinkedAccountsResponseSchema,
  PanelFindAndLinkAccountsResponseSchema,
  PlayerNotesPageResponseSchema,
  PlayerPunishmentsPageResponseSchema,
  PlayerReplaysResponseSchema,
  PlayerSearchResultsResponseSchema,
  type PlayerDetailResponse,
  type PlayerReplayResponse,
  type PlayerSearchResult,
} from '@proto/modl/v1/player_panel_pb.ts';

export interface PlayerReplaySummary {
  replayId: string;
  targetUuid: string;
  targetName: string;
  mcVersion: string;
  fileSize: number;
  createdAt: string;
  status: string;
  replayUrl: string;
}

export interface PlayerPresence {
  isOnline: boolean;
  firstJoined: string | null;
  lastSeen: string | null;
}

const presenceText = z.string().min(1).optional().catch(undefined);

const playerPresenceSchema = z.object({
  isOnline: z.boolean().catch(false),
  firstJoin: presenceText,
  lastLogout: presenceText,
});

function playerPresence(data: JsonObject | undefined): PlayerPresence {
  const parsed = playerPresenceSchema.safeParse(data ?? {});
  if (!parsed.success) return { isOnline: false, firstJoined: null, lastSeen: null };
  return {
    isOnline: parsed.data.isOnline,
    firstJoined: parsed.data.firstJoin ?? null,
    lastSeen: parsed.data.lastLogout ?? null,
  };
}

export type VpnStatusId = 'yes' | 'no' | 'unknown';

function vpnStatusOf(status: VpnStatus): VpnStatusId {
  switch (status) {
    case VpnStatus.YES:
      return 'yes';
    case VpnStatus.NO:
      return 'no';
    case VpnStatus.UNKNOWN:
    case VpnStatus.UNSPECIFIED:
      return 'unknown';
  }
}

const mapIpEntry = (entry: IPEntry) => ({
  ...entry,
  loginCount: toNum(entry.loginCount),
  vpnStatus: vpnStatusOf(entry.vpnStatus),
});

const mapPlayerDetail = (player: PlayerDetailResponse) => ({
  ...player,
  ipAddresses: player.ipAddresses.map(mapIpEntry),
  latestIPData: player.latestIpData === undefined ? undefined : mapIpEntry(player.latestIpData),
  presence: playerPresence(player.data),
  punishments: player.punishments.map(mapPunishment),
});

export type PlayerDetail = ReturnType<typeof mapPlayerDetail>;

const mapReplay = (replay: PlayerReplayResponse): PlayerReplaySummary => ({
  replayId: replay.replayId,
  targetUuid: replay.targetUuid,
  targetName: replay.targetName,
  mcVersion: replay.mcVersion,
  fileSize: toNum(replay.fileSize),
  createdAt: new Date(toNum(replay.createdAt)).toISOString(),
  status: replay.status,
  replayUrl: replay.replayUrl,
});

export function usePlayer(uuid: string) {
  return useQuery({
    queryKey: playerQueryKey(uuid),
    queryFn: async () => {
      const response = await protoFetchOrNull(PlayerDetailResponseSchema, `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}`);
      return response ? mapPlayerDetail(response) : null;
    },
    enabled: !!uuid,
    staleTime: 30_000,
    refetchOnWindowFocus: true
  });
}

function laterPagePath(uuid: string, records: 'notes' | 'punishments', cursor: string): string {
  return `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/${records}?cursor=${encodeURIComponent(cursor)}`;
}

export function useLaterNotes(uuid: string, firstCursor: string) {
  return useLaterRecords({
    ownerKey: laterNotesKey(uuid),
    firstCursor,
    fetchPage: async (cursor, signal) => {
      const page = await protoFetch(PlayerNotesPageResponseSchema, laterPagePath(uuid, 'notes', cursor), { signal });
      return { records: page.notes, nextCursor: page.nextCursor };
    },
  });
}

export function useLaterPunishments(uuid: string, firstCursor: string) {
  return useLaterRecords({
    ownerKey: laterPunishmentsKey(uuid),
    firstCursor,
    fetchPage: async (cursor, signal) => {
      const page = await protoFetch(PlayerPunishmentsPageResponseSchema, laterPagePath(uuid, 'punishments', cursor), { signal });
      return { records: page.punishments.map(mapPunishment), nextCursor: page.nextCursor };
    },
  });
}

export function useLinkedAccounts(uuid: string) {
  return useQuery({
    queryKey: linkedPlayersQueryKey(uuid),
    queryFn: async () => {
      const response = await protoFetchOrNull(
        PanelLinkedAccountsResponseSchema,
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/linked`,
      );
      return { linkedAccounts: response?.linkedAccounts ?? [] };
    },
    enabled: !!uuid,
    staleTime: 30_000,
    refetchOnWindowFocus: true
  });
}

function linkedAccountSearchQuery(minecraftUuid: string) {
  return queryOptions({
    queryKey: linkedAccountSearchQueryKey(minecraftUuid),
    queryFn: async () => {
      const result = await protoFetch(
        PanelFindAndLinkAccountsResponseSchema,
        `${PANEL_PLAYERS_PATH}/${encodeURIComponent(minecraftUuid)}/find-linked`,
        { method: 'POST' },
      );
      void queryClient.invalidateQueries({ queryKey: linkedPlayersQueryKey(minecraftUuid) });
      void queryClient.invalidateQueries({ queryKey: playerQueryKey(minecraftUuid), exact: true });
      return result;
    },
    staleTime: Infinity,
    gcTime: Infinity,
  });
}

export function useLinkedAccountSearch(minecraftUuid: string, searchOnce: boolean) {
  const search = useQuery({ ...linkedAccountSearchQuery(minecraftUuid), enabled: false });
  useEffect(() => {
    if (searchOnce && minecraftUuid !== '') queryClient.query(linkedAccountSearchQuery(minecraftUuid)).catch(noop);
  }, [searchOnce, minecraftUuid]);
  return search;
}

export function useAddPlayerNote() {
  return useMutation({
    mutationFn: async ({ uuid, text }: { uuid: string; text: string }) => {
      const request = create(CreatePlayerNoteRequestSchema, { text });
      return protoSend('POST', `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/notes`, CreatePlayerNoteRequestSchema, request, SimpleResponseSchema);
    },
    onSuccess: (_data, variables) => {
      void queryClient.invalidateQueries({ queryKey: playerQueryKey(variables.uuid) });
    }
  });
}

export function usePlayerReplays(uuid: string) {
  return useQuery<PlayerReplaySummary[]>({
    queryKey: playerReplaysQueryKey(uuid),
    queryFn: async () => {
      const response = await protoFetchOrNull(PlayerReplaysResponseSchema, `${PANEL_PLAYERS_PATH}/${encodeURIComponent(uuid)}/replays`);
      return response ? response.items.map(mapReplay) : [];
    },
    enabled: !!uuid,
    staleTime: 30000,
    refetchOnWindowFocus: true
  });
}

const PLAYER_SEARCH_MIN_LENGTH = 2;
const PLAYER_SEARCH_DEBOUNCE_MS = 300;

export type PlayerSearch =
  | { readonly state: 'inactive' }
  | { readonly state: 'pending' }
  | { readonly state: 'failed'; readonly retry: () => void }
  | { readonly state: 'settled'; readonly players: readonly PlayerSearchResult[] };

const NO_PLAYERS: readonly PlayerSearchResult[] = [];
const INACTIVE_PLAYER_SEARCH: PlayerSearch = { state: 'inactive' };
const PENDING_PLAYER_SEARCH: PlayerSearch = { state: 'pending' };

export function usePlayerSearch(searchQuery: string): PlayerSearch {
  const trimmedQuery = searchQuery.trim();
  const debouncedQuery = useDebouncedValue(trimmedQuery, PLAYER_SEARCH_DEBOUNCE_MS);
  const active = trimmedQuery.length >= PLAYER_SEARCH_MIN_LENGTH;
  const search = useQuery({
    queryKey: ['player-search', debouncedQuery],
    queryFn: async ({ signal }) => {
      const response = await protoFetch(
        PlayerSearchResultsResponseSchema,
        `${PANEL_PLAYERS_PATH}?search=${encodeURIComponent(debouncedQuery)}`,
        { signal },
      );
      return response.items;
    },
    enabled: active && debouncedQuery.length >= PLAYER_SEARCH_MIN_LENGTH,
    staleTime: 1000 * 60,
  });
  const { refetch } = search;
  const retry = useCallback(() => { void refetch(); }, [refetch]);

  if (!active) return INACTIVE_PLAYER_SEARCH;
  if (debouncedQuery !== trimmedQuery) return PENDING_PLAYER_SEARCH;
  if (search.isError && search.data === undefined) return { state: 'failed', retry };
  if (search.isPending) return PENDING_PLAYER_SEARCH;
  return { state: 'settled', players: search.data };
}

export function foundPlayers(search: PlayerSearch): readonly PlayerSearchResult[] {
  return search.state === 'settled' ? search.players : NO_PLAYERS;
}
