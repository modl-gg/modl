import type { QueryClient } from '@tanstack/react-query';

import { AUDIT_QUERY_ROOTS, PUNISHMENT_LIST_QUERY_ROOTS } from '@/features/audit/audit-query-keys.ts';
import {
  ACTIVE_PUNISHMENT_SEARCH_QUERY_ROOT,
  PANEL_PUNISHMENTS_QUERY_ROOT,
  PUNISHMENT_LOOKUP_QUERY_ROOT,
  punishmentQueryKey,
} from '@/features/punishment/punishment-query-keys.ts';
import {
  DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT,
  DASHBOARD_RECENT_TICKETS_QUERY_ROOT,
} from '@/features/dashboard/dashboard-query-keys.ts';
import { HOMEPAGE_CONTENT_QUERY_KEYS } from '@/features/homepage/homepage-query-keys.ts';
import { KNOWLEDGEBASE_CONTENT_QUERY_KEYS } from '@/features/knowledgebase/knowledgebase-query-keys.ts';
import {
  PANEL_PLAYERS_QUERY_ROOT,
  linkedPlayersQueryKey,
  playerQueryKey,
} from '@/features/player/player-query-keys.ts';
import { PANEL_TICKETS_QUERY_ROOT, TICKET_UPDATES_QUERY_ROOTS } from '@/features/ticket/ticket-query-keys.ts';
import { isSettingsQueryKey } from '../settings-queries.ts';

export interface QueryScope {
  readonly scope: 'settings';
}

export type InvalidationTarget = readonly unknown[] | QueryScope;

export const SETTINGS_TARGETS: readonly InvalidationTarget[] = [{ scope: 'settings' }];

export const AUDIT_TARGETS: readonly InvalidationTarget[] = AUDIT_QUERY_ROOTS;

export const KNOWLEDGEBASE_TARGETS: readonly InvalidationTarget[] = KNOWLEDGEBASE_CONTENT_QUERY_KEYS;

export const HOMEPAGE_TARGETS: readonly InvalidationTarget[] = HOMEPAGE_CONTENT_QUERY_KEYS;

export const NOTIFICATION_TARGETS: readonly InvalidationTarget[] = TICKET_UPDATES_QUERY_ROOTS;

export const TICKET_SUMMARY_TARGETS: readonly InvalidationTarget[] = [
  DASHBOARD_RECENT_TICKETS_QUERY_ROOT,
  ...NOTIFICATION_TARGETS,
];

export const TICKET_TARGETS: readonly InvalidationTarget[] = [PANEL_TICKETS_QUERY_ROOT, ...TICKET_SUMMARY_TARGETS];

export function playerInvalidationTargets(playerUuid?: string): readonly InvalidationTarget[] {
  return playerUuid
    ? [playerQueryKey(playerUuid), linkedPlayersQueryKey(playerUuid)]
    : [PANEL_PLAYERS_QUERY_ROOT];
}

export function punishmentInvalidationTargets(punishmentId?: string, playerUuid?: string): readonly InvalidationTarget[] {
  return [
    ...playerInvalidationTargets(playerUuid),
    ...(punishmentId
      ? [punishmentQueryKey(punishmentId), ACTIVE_PUNISHMENT_SEARCH_QUERY_ROOT]
      : [PANEL_PUNISHMENTS_QUERY_ROOT]),
    PUNISHMENT_LOOKUP_QUERY_ROOT,
    ...PUNISHMENT_LIST_QUERY_ROOTS,
    DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT,
  ];
}

function isQueryScope(target: InvalidationTarget): target is QueryScope {
  return !Array.isArray(target);
}

export async function invalidateTargets(
  queryClient: Pick<QueryClient, 'invalidateQueries'>,
  targets: readonly InvalidationTarget[],
): Promise<void> {
  await Promise.all(targets.map(async (target) => queryClient.invalidateQueries(
    isQueryScope(target)
      ? { predicate: (query) => isSettingsQueryKey(query.queryKey) }
      : { queryKey: target },
  )));
}
