import { useTranslation } from 'react-i18next';
import { usePermissions } from '@/app/session/use-permissions';
import { useSettingsPageCanModify } from './SettingsPageFrame';

export function useOwnerOnlyHint(): string | undefined {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const canModify = useSettingsPageCanModify();
  return isSuperAdmin || !canModify ? undefined : t('settings.needs.owner');
}
