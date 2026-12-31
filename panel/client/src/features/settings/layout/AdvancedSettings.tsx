import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { FoldedSection } from '@/components/ui/FoldedSection';

export function AdvancedSettings({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  return <FoldedSection label={t('common.advanced')}>{children}</FoldedSection>;
}
