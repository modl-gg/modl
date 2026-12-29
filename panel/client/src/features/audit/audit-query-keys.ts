export const AUDIT_PUNISHMENT_TYPES_KEY = ['audit-punishment-types'] as const;
export const AUDIT_PUNISHMENT_STAFF_KEY = ['audit-punishment-staff'] as const;
export const AUDIT_LOG_QUERY_KEY = ['audit-log'] as const;

export const AUDIT_CHART_QUERY_ROOTS = [
  ['staff-performance'],
  ['punishment-analytics'],
  ['player-activity'],
  ['ticket-analytics'],
] as const;

export const PUNISHMENT_LIST_QUERY_ROOTS = [
  ['punishments-list'],
  ['staff-details'],
  AUDIT_PUNISHMENT_TYPES_KEY,
] as const;

export const AUDIT_QUERY_ROOTS = [
  ...AUDIT_CHART_QUERY_ROOTS,
  ...PUNISHMENT_LIST_QUERY_ROOTS,
  AUDIT_PUNISHMENT_STAFF_KEY,
  AUDIT_LOG_QUERY_KEY,
] as const;
