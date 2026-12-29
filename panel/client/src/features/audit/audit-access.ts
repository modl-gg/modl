import { PERMISSIONS } from '@/app/session/permissions.ts';

export type AuditTab = 'overview' | 'tickets' | 'punishments' | 'staff' | 'players' | 'log';

export interface AuditAccess {
  readonly analytics: boolean;
  readonly logs: boolean;
}

export const AUDIT_PAGE_PERMISSIONS: readonly string[] = [
  PERMISSIONS.ADMIN_AUDIT_VIEW_ANALYTICS,
  PERMISSIONS.ADMIN_AUDIT_VIEW_LOGS,
];

const AUDIT_TAB_ORDER = ['overview', 'tickets', 'punishments', 'staff', 'players', 'log'] as const satisfies readonly AuditTab[];

export function auditAccess(granted: readonly string[]): AuditAccess {
  return {
    analytics: granted.includes(PERMISSIONS.ADMIN_AUDIT_VIEW_ANALYTICS),
    logs: granted.includes(PERMISSIONS.ADMIN_AUDIT_VIEW_LOGS),
  };
}

export function auditTabAllowed(tab: AuditTab, access: AuditAccess): boolean {
  switch (tab) {
    case 'overview':
    case 'tickets':
    case 'players':
      return access.analytics;
    case 'punishments':
      return access.analytics || access.logs;
    case 'staff':
    case 'log':
      return access.logs;
  }
}

export function auditTabs(access: AuditAccess): readonly AuditTab[] {
  return AUDIT_TAB_ORDER.filter((tab) => auditTabAllowed(tab, access));
}

export function shownAuditTab(selected: AuditTab, access: AuditAccess): AuditTab {
  if (auditTabAllowed(selected, access)) return selected;
  return auditTabs(access)[0] ?? selected;
}
