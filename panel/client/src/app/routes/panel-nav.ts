import { AUDIT_PAGE_PERMISSIONS } from '@/features/audit/audit-access.ts';
import { PERMISSIONS, canViewPlayers } from '../session/permissions.ts';
import { LOOKUP_PATH } from '@/features/player/player-links.ts';
import { SETTINGS_ROOT_PATH } from '@/features/settings/settings-access.ts';

export type PanelNavId = 'home' | 'lookup' | 'tickets' | 'audit' | 'settings';

export interface PanelNavEntry {
  readonly id: PanelNavId;
  readonly path: string;
}

const PANEL_NAV_ENTRIES = [
  { id: 'home', path: '/panel' },
  { id: 'lookup', path: LOOKUP_PATH },
  { id: 'tickets', path: '/panel/tickets' },
  { id: 'audit', path: '/panel/audit' },
  { id: 'settings', path: SETTINGS_ROOT_PATH },
] as const satisfies readonly PanelNavEntry[];

function navEntryAllowed(id: PanelNavId, granted: readonly string[]): boolean {
  switch (id) {
    case 'home':
    case 'settings':
      return true;
    case 'lookup':
      return canViewPlayers(granted);
    case 'tickets':
      return granted.includes(PERMISSIONS.TICKET_VIEW_ALL);
    case 'audit':
      return AUDIT_PAGE_PERMISSIONS.some((permission) => granted.includes(permission));
  }
}

export function panelNavEntries(granted: readonly string[]): readonly PanelNavEntry[] {
  return PANEL_NAV_ENTRIES.filter((entry) => navEntryAllowed(entry.id, granted));
}
