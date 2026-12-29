import { queryOptions, useQuery } from '@tanstack/react-query';
import { PlayerSearchResultsResponseSchema } from '@proto/modl/v1/player_panel_pb.ts';
import { PunishmentResponseSchema, type PunishmentResponse } from '@proto/modl/v1/punishment_pb.ts';
import { exactPlayerMatch, isPlayerUuid, isSearchablePlayerName, type LookedUpPlayer } from '@/features/player/player-lookup';
import { protoFetch, protoFetchOrNull } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';
import { useDebouncedValue } from '@/lib/use-debounced-value';
import { PANEL_PLAYERS_PATH } from './player-query-keys';
import { PANEL_PUNISHMENTS_PATH, punishmentLookupQueryKey } from '@/features/punishment/punishment-query-keys';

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

export interface PunishmentLookupResult {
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

function toPunishmentLookupResult(punishment: PunishmentResponse): PunishmentLookupResult {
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
}

export interface PunishmentLookup {
  lookedUpId: string;
  found: PunishmentLookupResult | null;
}

export function usePunishmentLookup(punishmentId: string, debounceMs = 300) {
  const debouncedId = useDebouncedValue(punishmentId, debounceMs);

  return useQuery({
    queryKey: punishmentLookupQueryKey(debouncedId),
    queryFn: async (): Promise<PunishmentLookup> => {
      const punishment = await protoFetchOrNull(PunishmentResponseSchema, `${PANEL_PUNISHMENTS_PATH}/${encodeURIComponent(debouncedId)}`);
      return { lookedUpId: debouncedId, found: punishment && toPunishmentLookupResult(punishment) };
    },
    enabled: debouncedId.trim() !== '',
    staleTime: 1000 * 60 * 5,
    retry: false
  });
}
