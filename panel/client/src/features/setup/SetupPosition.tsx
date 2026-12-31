import { useTranslation } from 'react-i18next';
import { SETUP_SCREEN_COUNT, screenPosition, type SetupScreen } from '@/features/setup/setup-steps';

export function SetupPosition({ screen }: { screen: SetupScreen }) {
  const { t } = useTranslation();

  return <p className="mb-2 text-sm font-medium text-muted-foreground md:hidden">{t('pages.setup.stepper.position', { current: screenPosition(screen), total: SETUP_SCREEN_COUNT })}</p>;
}
