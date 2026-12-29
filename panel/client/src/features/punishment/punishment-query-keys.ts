import { PANEL_PLAYERS_PATH } from '@/features/player/player-query-keys.ts';

export const PANEL_PUNISHMENTS_PATH = `${PANEL_PLAYERS_PATH}/punishments`;
export const PUNISHMENT_TYPES_PATH = '/v1/panel/settings/punishment-types';
export const PANEL_PUNISHMENTS_QUERY_ROOT = [PANEL_PUNISHMENTS_PATH] as const;
export const ACTIVE_PUNISHMENT_SEARCH_QUERY_ROOT = [PANEL_PUNISHMENTS_PATH, 'search'] as const;
export const PUNISHMENT_LOOKUP_QUERY_ROOT = ['punishment-lookup'] as const;

export function punishmentQueryKey(punishmentId: string | null) {
  return [PANEL_PUNISHMENTS_PATH, punishmentId] as const;
}

export function linkedBansQueryKey(punishmentId: string | null) {
  return [PANEL_PUNISHMENTS_PATH, punishmentId, 'linked-bans'] as const;
}

export function activePunishmentSearchQueryKey(query: string) {
  return [...ACTIVE_PUNISHMENT_SEARCH_QUERY_ROOT, query] as const;
}

export function punishmentLookupQueryKey(punishmentId: string) {
  return [...PUNISHMENT_LOOKUP_QUERY_ROOT, punishmentId] as const;
}
