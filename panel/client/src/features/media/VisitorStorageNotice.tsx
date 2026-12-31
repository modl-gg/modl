import { useTranslation } from 'react-i18next';
import { useVisitorStorageFull } from '@/app/use-public-settings';

export function VisitorStorageNotice() {
  const { t } = useTranslation();
  return useVisitorStorageFull()
    ? <p className="text-sm text-muted-foreground">{t('refusals.visitorStorageFull')}</p>
    : null;
}
