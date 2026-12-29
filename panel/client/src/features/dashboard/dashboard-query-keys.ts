const DASHBOARD_PATH = '/v1/panel/dashboard';

export const DASHBOARD_RECENT_TICKETS_PATH = `${DASHBOARD_PATH}/recent-tickets`;
export const DASHBOARD_RECENT_PUNISHMENTS_PATH = `${DASHBOARD_PATH}/recent-punishments`;

export const DASHBOARD_RECENT_TICKETS_QUERY_ROOT = [DASHBOARD_RECENT_TICKETS_PATH] as const;
export const DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT = [DASHBOARD_RECENT_PUNISHMENTS_PATH] as const;

export function recentTicketsQueryKey(limit: number) {
  return [DASHBOARD_RECENT_TICKETS_PATH, limit] as const;
}

export function recentPunishmentsQueryKey(limit: number) {
  return [DASHBOARD_RECENT_PUNISHMENTS_PATH, limit] as const;
}
