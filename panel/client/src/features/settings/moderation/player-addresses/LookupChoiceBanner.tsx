import { useTranslation } from 'react-i18next';
import { Link } from 'wouter';
import { StatusBanner } from '@/components/ui/StatusBanner';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { useDismissLookupChoice, usePlayerAddressSettings } from '@/features/settings/moderation/player-addresses/player-addresses';
import { useIsSettingsPage } from '@/features/settings/use-is-settings-page';
import { settingsPagePath } from '@/features/settings/settings-access';

export function LookupChoiceBanner() {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const settings = usePlayerAddressSettings(isSuperAdmin);
  const dismiss = useDismissLookupChoice();
  const onPlayerAddressesPage = useIsSettingsPage('player-addresses');
  if (!isSuperAdmin || onPlayerAddressesPage || settings.data?.lookupChoicePending !== true) return null;

  return (
    <StatusBanner
        variant="info"
        title={t('settings.playerAddresses.choiceBannerTitle')}
        dismissible={!dismiss.isPending}
        onDismiss={() => {
          dismiss.mutate(undefined, {
            onError: () => {
              toast({ title: t('toast.error'), description: t('settings.playerAddresses.saveFailed'), variant: 'destructive' });
            },
          });
        }}
      >
        <p>{t('settings.playerAddresses.choiceBannerText')}</p>
        <Link href={settingsPagePath('player-addresses')} className="underline">{t('settings.playerAddresses.choiceBannerAction')}</Link>
    </StatusBanner>
  );
}
