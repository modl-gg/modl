import {
  AUDIT_QUERY_ROOTS,
  PUNISHMENT_CHANGE_QUERY_ROOTS,
  PUNISHMENT_SUMMARY_QUERY_ROOTS,
} from '../hooks/data/audit-query-keys.ts';
import {
  ACTIVE_PUNISHMENT_SEARCH_QUERY_ROOT,
  PUNISHMENT_LOOKUP_QUERY_ROOT,
  punishmentQueryKey,
} from '../hooks/data/punishment-query-keys.ts';
import {
  DASHBOARD_METRICS_QUERY_ROOT,
  DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT,
  DASHBOARD_RECENT_TICKETS_QUERY_ROOT,
} from '../hooks/data/dashboard-query-keys.ts';
import { HOMEPAGE_CONTENT_QUERY_KEYS } from '../hooks/data/homepage-query-keys.ts';
import { KNOWLEDGEBASE_CONTENT_QUERY_KEYS } from '../hooks/data/knowledgebase-query-keys.ts';
import {
  PANEL_PLAYERS_QUERY_ROOT,
  linkedPlayersQueryKey,
  playerQueryKey,
} from '../hooks/data/player-query-keys.ts';
import {
  PANEL_TICKETS_QUERY_ROOT,
  TICKET_COUNTS_QUERY_ROOT,
  panelTicketQueryKey,
} from '../hooks/data/ticket-query-keys.ts';

export interface QueryScope {
  readonly scope: 'settings';
}

export type InvalidationTarget = readonly unknown[] | QueryScope;

export const SETTINGS_TARGETS: readonly InvalidationTarget[] = [{ scope: 'settings' }];

export const DASHBOARD_TARGETS: readonly InvalidationTarget[] = [
  DASHBOARD_METRICS_QUERY_ROOT,
  DASHBOARD_RECENT_TICKETS_QUERY_ROOT,
  DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT,
];

const TICKET_DASHBOARD_TARGETS: readonly InvalidationTarget[] = [
  DASHBOARD_METRICS_QUERY_ROOT,
  DASHBOARD_RECENT_TICKETS_QUERY_ROOT,
];

export const AUDIT_TARGETS: readonly InvalidationTarget[] = AUDIT_QUERY_ROOTS;

const PUNISHMENT_SUMMARY_TARGETS: readonly InvalidationTarget[] = PUNISHMENT_SUMMARY_QUERY_ROOTS;

export const KNOWLEDGEBASE_TARGETS: readonly InvalidationTarget[] = KNOWLEDGEBASE_CONTENT_QUERY_KEYS;

export const HOMEPAGE_TARGETS: readonly InvalidationTarget[] = HOMEPAGE_CONTENT_QUERY_KEYS;

export const NOTIFICATION_TARGETS: readonly InvalidationTarget[] = [
  ['/v1/panel/ticket-subscriptions/updates'],
  ['/v1/panel/ticket-subscriptions/assigned-updates'],
];

export function ticketInvalidationTargets(ticketId?: string): InvalidationTarget[] {
  return [
    PANEL_TICKETS_QUERY_ROOT,
    TICKET_COUNTS_QUERY_ROOT,
    ...(ticketId ? [panelTicketQueryKey(ticketId)] : []),
    ...TICKET_DASHBOARD_TARGETS,
  ];
}

export function playerInvalidationTargets(playerUuid?: string): InvalidationTarget[] {
  return playerUuid
    ? [playerQueryKey(playerUuid), linkedPlayersQueryKey(playerUuid)]
    : [PANEL_PLAYERS_QUERY_ROOT];
}

export function punishmentInvalidationTargets(punishmentId?: string): InvalidationTarget[] {
  if (!punishmentId) return [...PUNISHMENT_CHANGE_QUERY_ROOTS];
  return [
    punishmentQueryKey(punishmentId),
    ACTIVE_PUNISHMENT_SEARCH_QUERY_ROOT,
    PUNISHMENT_LOOKUP_QUERY_ROOT,
    ...PUNISHMENT_SUMMARY_TARGETS,
  ];
}

export function isQueryScope(target: InvalidationTarget): target is QueryScope {
  return !Array.isArray(target);
}
