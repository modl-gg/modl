import { DASHBOARD_METRICS_QUERY_ROOT, DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT } from './dashboard-query-keys.ts';
import { PANEL_PLAYERS_QUERY_ROOT } from './player-query-keys.ts';
import { PANEL_PUNISHMENTS_QUERY_ROOT, PUNISHMENT_LOOKUP_QUERY_ROOT } from './punishment-query-keys.ts';

export const AUDIT_PUNISHMENT_TYPES_KEY = ['audit-punishment-types'] as const;

export const AUDIT_QUERY_ROOTS = [
  ['staff-performance'],
  ['punishment-analytics'],
  ['player-activity'],
  ['ticket-analytics'],
  ['punishments-list'],
  ['staff-details'],
  AUDIT_PUNISHMENT_TYPES_KEY,
] as const;

export const PUNISHMENT_DASHBOARD_QUERY_ROOTS = [
  DASHBOARD_METRICS_QUERY_ROOT,
  DASHBOARD_RECENT_PUNISHMENTS_QUERY_ROOT,
] as const;

export const PUNISHMENT_SUMMARY_QUERY_ROOTS = [...AUDIT_QUERY_ROOTS, ...PUNISHMENT_DASHBOARD_QUERY_ROOTS] as const;

export const PUNISHMENT_CHANGE_QUERY_ROOTS = [
  ...PUNISHMENT_SUMMARY_QUERY_ROOTS,
  PANEL_PLAYERS_QUERY_ROOT,
  PANEL_PUNISHMENTS_QUERY_ROOT,
  PUNISHMENT_LOOKUP_QUERY_ROOT,
] as const;
