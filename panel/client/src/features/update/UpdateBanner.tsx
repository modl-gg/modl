import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'wouter';
import { useIsSettingsPage } from '@/features/settings/use-is-settings-page';
import { Button } from '@/components/ui/Button';
import { StatusBanner } from '@/components/ui/StatusBanner';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import { isInstalling, useDismissUpdate, useUpdateStatus } from '@/features/update/updates';
import { canUpdateNow } from '@/features/update/update-instructions';
import { settingsPagePath } from '@/features/settings/settings-access';
import { UpdateNowDialog } from './UpdateNowDialog';
import { UpdateProgress } from './UpdateProgress';
import { updateErrorKey } from './update-errors';
import { useInstalledVersionReload } from './use-installed-version-reload';

const UPDATES_SETTINGS_PATH = settingsPagePath('updates');

export function UpdateBanner() {
  const { isSuperAdmin } = usePermissions();
  const onUpdatesPage = useIsSettingsPage('updates');
  if (!isSuperAdmin || onUpdatesPage) return null;
  return <SuperAdminUpdateBanner />;
}

function SuperAdminUpdateBanner() {
  const { t } = useTranslation();
  const status = useUpdateStatus();
  const dismiss = useDismissUpdate();
  const [dialogOpen, setDialogOpen] = useState(false);
  useInstalledVersionReload(status.data);
  const current = status.data;
  if (current === undefined) return null;
  const release = current.release;
  const busy = isInstalling(current);
  const { rollout } = current;
  const showRelease = release !== null && rollout === null && (!current.dismissed || busy);

  return (
    <>
      {current.incompatibleServers > 0 && (
        <StatusBanner variant="warning" title={t('updates.banner.incompatible', { servers: current.incompatibleServers })}>
          <Link href={UPDATES_SETTINGS_PATH} className="underline">{t('updates.banner.showServers')}</Link>
        </StatusBanner>
      )}
      {rollout !== null && (
        <StatusBanner variant="info" title={t(`updates.rollout.${rollout.phase}`, { version: rollout.version })}>
          <div className="space-y-2">
            <Link href={UPDATES_SETTINGS_PATH} className="underline">{t('updates.banner.showServers')}</Link>
            <UpdateProgress status={current} unreachable={status.isError} />
          </div>
        </StatusBanner>
      )}
      {showRelease && (
        <StatusBanner
          variant={release.critical ? 'error' : 'info'}
          title={t(release.critical ? 'updates.banner.critical' : 'updates.banner.available', { version: release.version })}
          action={
            <div className="flex flex-wrap gap-2">
              {canUpdateNow(release) ? (
                <Button
                  size="sm"
                  disabled={busy}
                  onClick={() => {
                    setDialogOpen(true);
                  }}
                >
                  {t('updates.banner.updateNow')}
                </Button>
              ) : (
                <Button size="sm" asChild>
                  <Link href={UPDATES_SETTINGS_PATH}>{t('updates.banner.howTo')}</Link>
                </Button>
              )}
              <Button
                size="sm"
                variant="secondary"
                disabled={dismiss.isPending || busy}
                onClick={() => {
                  dismiss.mutate(release.version, {
                    onError: (error) => {
                      toast({ title: t(updateErrorKey(error)), variant: 'destructive' });
                    },
                  });
                }}
              >
                {t('updates.banner.dismiss')}
              </Button>
            </div>
          }
        >
          <div className="space-y-2">
            <p>{t('updates.banner.current', { version: current.currentVersion })}</p>
            <UpdateProgress status={current} unreachable={status.isError} />
          </div>
        </StatusBanner>
      )}
      {release !== null && (
        <UpdateNowDialog key={release.version} status={current} release={release} open={dialogOpen} onOpenChange={setDialogOpen} />
      )}
    </>
  );
}
