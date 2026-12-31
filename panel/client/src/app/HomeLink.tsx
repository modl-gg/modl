import { useTranslation } from 'react-i18next';
import { Link } from 'wouter';
import { PUBLIC_HOME_PATH } from '@/app/routes/home-path';
import { useHomepageEnabled } from '@/app/use-public-settings';

export function HomeLink() {
  const { t } = useTranslation();
  if (!useHomepageEnabled()) return null;
  return (
    <div className="mb-6">
      <Link data-modl="back-link" href={PUBLIC_HOME_PATH} className="text-sm text-muted-foreground hover:text-foreground hover:underline">
        {t('common.backToHome')}
      </Link>
    </div>
  );
}
