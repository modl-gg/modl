import { queryOptions, useQuery } from '@tanstack/react-query';
import { PlayerSearchResultsResponseSchema } from '@proto/modl/v1/player_panel_pb.ts';
import { PunishmentResponseSchema } from '@proto/modl/v1/punishment_pb.ts';
import { exactPlayerMatch, isPlayerUuid, isSearchablePlayerName, type LookedUpPlayer } from '@/lib/player-lookup';
import { protoFetch } from '@/lib/proto-fetch';
import { toNum } from '@/lib/proto-ui';
import { useDebouncedValue } from './use-debounced-value';
import { PANEL_PLAYERS_PATH } from './data/player-query-keys';
import { PANEL_PUNISHMENTS_PATH, punishmentLookupQueryKey } from './data/punishment-query-keys';

export function playerLookupQueryOptions(identifier: string) {
  return queryOptions({
    queryKey: ['player-lookup', identifier],
    queryFn: async (): Promise<LookedUpPlayer | null> => {
      if (isPlayerUuid(identifier)) {
        return { uuid: identifier, username: identifier };
      }
      if (!isSearchablePlayerName(identifier)) {
        return null;
      }
      const { items } = await protoFetch(
        PlayerSearchResultsResponseSchema,
        `${PANEL_PLAYERS_PATH}?search=${encodeURIComponent(identifier)}`,
      );
      return exactPlayerMatch(items, identifier);
    },
    staleTime: 1000 * 60 * 5,
    retry: false
  });
}

interface PunishmentLookupResult {
  playerUuid: string;
  playerUsername: string;
  punishment: {
    id: string;
    type: string;
    reason?: string | undefined;
    severity?: string | undefined;
    status?: string | undefined;
    issued: number;
    expiry?: number | undefined;
    active: boolean;
  };
}

export function usePunishmentLookup(punishmentId: string, debounceMs = 300) {
  const debouncedId = useDebouncedValue(punishmentId, debounceMs);

  return useQuery({
    queryKey: punishmentLookupQueryKey(debouncedId),
    queryFn: async (): Promise<PunishmentLookupResult> => {
      if (!debouncedId) throw new Error('No punishment ID provided');

      const punishment = await protoFetch(
        PunishmentResponseSchema,
        `${PANEL_PUNISHMENTS_PATH}/${encodeURIComponent(debouncedId)}`,
      );
      return {
        playerUuid: punishment.playerUuid ?? '',
        playerUsername: punishment.playerUsername ?? '',
        punishment: {
          id: punishment.id,
          type: punishment.type,
          reason: punishment.reason,
          severity: punishment.severity,
          status: punishment.status,
          issued: toNum(punishment.issued),
          expiry: punishment.expires === undefined ? undefined : toNum(punishment.expires),
          active: punishment.active,
        },
      };
    },
    enabled: debouncedId.length > 0,
    staleTime: 1000 * 60 * 5,
    retry: false
  });
}
