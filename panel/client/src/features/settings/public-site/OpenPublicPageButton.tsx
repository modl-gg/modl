import { useTranslation } from 'react-i18next';
import { SquareArrowOutUpRight } from 'lucide-react';
import { useHomepageEnabled } from '@/app/use-public-settings';
import { usePublicPreview } from '@/app/routes/use-home-path';
import { PUBLIC_HOME_PATH, type PublicPreview } from '@/app/routes/home-path';
import { openExternalUrl } from '@/lib/utils';
import { SettingsPageActionButton } from '../layout/SettingsPageFrame';

function OpenPublicPageButton({ label, path }: { label: string; path: string }) {
  return <SettingsPageActionButton icon={SquareArrowOutUpRight} label={label} onClick={() => { openExternalUrl(path); }} />;
}

export function OpenHomepageButton() {
  const { t } = useTranslation();
  const homepageEnabled = useHomepageEnabled();
  if (!homepageEnabled) return null;
  return <OpenPublicPageButton label={t('settings.homepage.openHomepage')} path={PUBLIC_HOME_PATH} />;
}

function usePreviewLabel(page: PublicPreview['page']): string {
  const { t } = useTranslation();
  switch (page) {
    case 'homepage':
      return t('settings.homepage.openHomepage');
    case 'knowledgebase':
      return t('settings.theme.openKnowledgebase');
  }
}

export function OpenPublicSiteButton() {
  const preview = usePublicPreview();
  const label = usePreviewLabel(preview.page);
  return <OpenPublicPageButton label={label} path={preview.path} />;
}
