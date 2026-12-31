import type { ComponentProps } from 'react';
import { useTranslation } from 'react-i18next';
import { NumberField } from '../../layout/SettingFields';

export function DaysField(props: Omit<ComponentProps<typeof NumberField>, 'unit' | 'layout'>) {
  const { t } = useTranslation();
  return <NumberField {...props} layout="row" unit={t('settings.dataRetention.days')} />;
}
