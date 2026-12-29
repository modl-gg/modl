import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { FileText, Home, Search, Settings, Ticket } from 'lucide-react';
import { usePermissions } from '@/app/session/use-permissions';
import { panelNavEntries, type PanelNavId } from '@/app/routes/panel-nav';

export interface PanelNavItem {
  readonly id: PanelNavId;
  readonly path: string;
  readonly label: string;
  readonly icon: ReactNode;
}

interface NavPresentation {
  readonly label: string;
  readonly icon: ReactNode;
}

function navPresentation(id: PanelNavId, t: TFunction): NavPresentation {
  switch (id) {
    case 'home':
      return { label: t('nav.home'), icon: <Home className="h-5 w-5" /> };
    case 'lookup':
      return { label: t('nav.lookup'), icon: <Search className="h-5 w-5" /> };
    case 'tickets':
      return { label: t('nav.tickets'), icon: <Ticket className="h-5 w-5" /> };
    case 'audit':
      return { label: t('nav.audit'), icon: <FileText className="h-5 w-5" /> };
    case 'settings':
      return { label: t('nav.settings'), icon: <Settings className="h-5 w-5" /> };
  }
}

export function usePanelNavItems(): readonly PanelNavItem[] {
  const { t } = useTranslation();
  const { userPermissions } = usePermissions();
  return panelNavEntries(userPermissions).map((entry) => ({ ...entry, ...navPresentation(entry.id, t) }));
}
