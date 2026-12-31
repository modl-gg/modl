import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { FoldedSettings } from './FoldedSettings';

export function AdvancedSettings({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  return <FoldedSettings label={t('common.advanced')}>{children}</FoldedSettings>;
}
