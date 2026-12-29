import { useEffect, useSyncExternalStore } from 'react';
import { useLocation } from 'wouter';
import { useTranslation } from 'react-i18next';
import defaultIcon from '@/assets/modl-favicon.svg';
import { usePublicSettings } from '@/app/use-public-settings';
import { pageTitleKey } from '@/app/routes/app-pages';
import { documentTitleOf } from '@/app/document-title';
import { currentPageName, subscribeToPageName } from '@/lib/navigation/page-name';

const FAVICON_RELS = ['icon', 'apple-touch-icon'] as const;

function usesPanelIcon(location: string): boolean {
  return location.startsWith('/panel') || location.startsWith('/setup');
}

function showFavicon(href: string): void {
  for (const rel of FAVICON_RELS) {
    const existing = document.head.querySelector<HTMLLinkElement>(`link[rel="${rel}"]`);
    const link = existing ?? document.head.appendChild(document.createElement('link'));
    link.rel = rel;
    link.removeAttribute('type');
    if (link.getAttribute('href') !== href) link.setAttribute('href', href);
  }
}

export function useDocumentTitle() {
  const { t } = useTranslation();
  const { data: publicSettings, isLoading } = usePublicSettings();
  const [location] = useLocation();
  const pageName = useSyncExternalStore(subscribeToPageName, currentPageName);
  const titleKey = pageTitleKey(location);
  const serverDisplayName = publicSettings?.serverDisplayName || '';
  const panelIconUrl = publicSettings?.panelIconUrl || '';
  const homepageIconUrl = publicSettings?.homepageIconUrl || '';
  const faviconUrl = (usesPanelIcon(location) ? panelIconUrl : homepageIconUrl) || defaultIcon;

  const title = documentTitleOf({ pageName, pathTitle: titleKey === null ? null : t(titleKey), serverName: serverDisplayName });
  const documentTitle = isLoading ? t('common.loading') : title || t('pageTitles.panel');

  useEffect(() => {
    document.title = documentTitle;
  }, [documentTitle]);

  useEffect(() => {
    showFavicon(faviconUrl);
  }, [faviconUrl]);

  return {
    serverDisplayName,
    panelIconUrl,
    homepageIconUrl,
  };
}
