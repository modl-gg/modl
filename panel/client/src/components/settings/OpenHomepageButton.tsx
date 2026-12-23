import { useTranslation } from 'react-i18next';
import { SquareArrowOutUpRight } from 'lucide-react';
import { useHomepageEnabled } from '@/hooks/use-public-settings';
import { PUBLIC_HOME_PATH } from '@/lib/home-path';
import { openExternalUrl } from '@/lib/utils';
import { SettingsPageActionButton } from './layout/SettingsPageFrame';

export function OpenHomepageButton() {
  const { t } = useTranslation();
  const homepageEnabled = useHomepageEnabled();
  if (!homepageEnabled) return null;
  return (
    <SettingsPageActionButton icon={SquareArrowOutUpRight} label={t('settings.homepage.openHomepage')} onClick={() => { openExternalUrl(PUBLIC_HOME_PATH); }} />
  );
}
