import { useCallback, useMemo } from 'react';
import { usePlayer, useLaterNotes, useLaterPunishments, useLinkedAccounts, useLinkedAccountSearch } from '@/features/player/players';
import { withLaterRecords } from '@/features/player/later-records';
import { usePlayerAllTickets } from '@/features/ticket/tickets';
import { usePunishmentTypes } from '@/features/punishment/punishments';
import { useLiveWatchList } from '@/features/settings/moderation/live-moderation/live-moderation';
import { useNow } from '@/lib/time/use-now';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { playerProfileAccess } from '@/app/session/permissions';
import { buildPlayerProfile, type PlayerProfile } from './player-profile';
import { usePunishmentTypeCatalog } from '@/features/punishment/issue/use-punishment-type-catalog';
import { hasPunishmentTypes } from '@/features/punishment/issue/punishment-categories';

const PLAYER_UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const PROFILE_CLOCK_MS = 30_000;

export type PlayerProfileView =
  | { readonly status: 'loaded'; readonly profile: PlayerProfile }
  | { readonly status: 'loading' | 'failed' | 'not-found'; readonly profile: null };

const LOADING_PROFILE: PlayerProfileView = { status: 'loading', profile: null };

export interface ProfileLoad {
  readonly error: Error | null;
  readonly retrying: boolean;
  readonly retry: () => void;
}

interface LoadedQuery {
  readonly error: Error | null;
  readonly isLoadingError: boolean;
  readonly isFetching: boolean;
  readonly refetch: () => Promise<unknown>;
}

function profileLoadOf(query: LoadedQuery): ProfileLoad {
  return {
    error: query.isLoadingError ? query.error : null,
    retrying: query.isFetching,
    retry: () => { void query.refetch(); },
  };
}

function validPlayerId(playerId: string): string {
  return PLAYER_UUID_PATTERN.test(playerId) ? playerId : '';
}

function profileViewOf(profile: PlayerProfile | null, query: { data: unknown; isLoading: boolean; isError: boolean }): PlayerProfileView {
  if (profile !== null) return { status: 'loaded', profile };
  if (query.isLoading) return LOADING_PROFILE;
  return { status: query.data === undefined && query.isError ? 'failed' : 'not-found', profile: null };
}

export function usePlayerProfile(requestedPlayerId: string) {
  const now = useNow(PROFILE_CLOCK_MS);
  const playerId = validPlayerId(requestedPlayerId);
  const { userPermissions, canReadPunishmentTypes, canModifyPunishments, isSuperAdmin, hasPermission } = usePermissions();
  const liveVoiceActive = useLiveWatchList({ enabled: hasPermission(PERMISSIONS.VOICE_WATCH) }).data?.voiceActive === true;
  const punishmentTypesQuery = usePunishmentTypes({ enabled: canReadPunishmentTypes });
  const { punishmentTypes, permittedTypesByCategory } = usePunishmentTypeCatalog(punishmentTypesQuery.data);
  const access = useMemo(
    () => playerProfileAccess(userPermissions, hasPunishmentTypes(permittedTypesByCategory), isSuperAdmin, liveVoiceActive),
    [userPermissions, permittedTypesByCategory, isSuperAdmin, liveVoiceActive],
  );
  const playerQuery = usePlayer(playerId);
  const ticketsQuery = usePlayerAllTickets(playerId, { enabled: access.tickets });
  const linkedAccountsQuery = useLinkedAccounts(playerId);
  const player = playerQuery.data;
  const linkedAccountSearch = useLinkedAccountSearch(playerId, canModifyPunishments && (player ?? null) !== null);

  const linkedAccounts = linkedAccountsQuery.data?.linkedAccounts;
  const laterNotes = useLaterNotes(playerId, player?.nextNotesCursor ?? '');
  const laterPunishments = useLaterPunishments(playerId, player?.nextPunishmentsCursor ?? '');
  const profile = player
    ? buildPlayerProfile(
      {
        ...player,
        notes: withLaterRecords(player.notes, laterNotes.records),
        punishments: withLaterRecords(player.punishments, laterPunishments.records),
      },
      linkedAccounts ?? [],
      punishmentTypes,
      now,
    )
    : null;

  const { refetch: refetchPlayer } = playerQuery;
  const { refetch: refetchLinkedAccounts } = linkedAccountsQuery;
  const { refetch: searchLinkedAccounts } = linkedAccountSearch;
  const refreshLinkedAccounts = useCallback(() => {
    if (canModifyPunishments) void searchLinkedAccounts();
    else void refetchLinkedAccounts();
  }, [canModifyPunishments, searchLinkedAccounts, refetchLinkedAccounts]);
  const retryLoad = useCallback(() => { void refetchPlayer(); }, [refetchPlayer]);
  const refresh = useCallback(() => {
    retryLoad();
    refreshLinkedAccounts();
  }, [retryLoad, refreshLinkedAccounts]);

  return {
    ...(punishmentTypesQuery.isLoading ? LOADING_PROFILE : profileViewOf(profile, playerQuery)),
    playerId,
    now,
    playerQuery,
    access,
    refresh,
    retryLoad,
    laterNotes,
    laterPunishments,
    tickets: ticketsQuery.data ?? [],
    ticketsLoad: profileLoadOf(ticketsQuery),
    isLoadingTickets: ticketsQuery.isLoading,
    linkedAccountsLoad: profileLoadOf(linkedAccountsQuery),
    isLoadingLinkedAccounts: linkedAccountsQuery.isLoading,
    isSearchingLinkedAccounts: linkedAccountSearch.isFetching,
    linkedAccountSearchFailed: linkedAccountSearch.isError,
    refreshLinkedAccounts,
    punishmentTypes,
    permittedTypesByCategory,
  };
}

export type PlayerProfileState = ReturnType<typeof usePlayerProfile>;
