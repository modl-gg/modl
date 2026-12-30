import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import { Switch } from '@/components/ui/Switch';
import { toast } from '@/components/ui/use-toast';
import {
  isInstalling,
  useCheckForUpdates,
  useSaveUpdateSettings,
  useUpdateStatus,
  type UpdatePreferences,
  type UpdateStatus,
} from '@/features/update/updates';
import { canUpdateNow } from '@/features/update/update-instructions';
import { ServerUpdates } from '@/features/update/ServerUpdates';
import { UpdateInstructions } from '@/features/update/UpdateInstructions';
import { UpdateNowDialog } from '@/features/update/UpdateNowDialog';
import { UpdateProgress } from '@/features/update/UpdateProgress';
import { updateErrorKey } from '@/features/update/update-errors';
import { useInstalledVersionReload } from '@/features/update/use-installed-version-reload';
import { SettingsLoading, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { useSettingsDraft } from '../save/use-settings-draft';
import { formatDateWithTime } from '@/lib/time/date-utils';

function CheckSummary({ status }: { status: UpdateStatus }) {
  const { t } = useTranslation();
  const lastChecked = status.lastCheckedAt === null ? null : formatDateWithTime(status.lastCheckedAt);
  const failure = status.lastOutcome === 'succeeded' ? null : status.lastOutcome;
  return (
    <div className="space-y-1 text-sm">
      <p>
        <span className="text-muted-foreground">{t('settings.updates.lastChecked')}: </span>
        {lastChecked ?? t('settings.updates.never')}
      </p>
      {failure !== null && <Notice variant="warning">{t(`settings.updates.outcome.${failure}`)}</Notice>}
    </div>
  );
}

function preferencesOf({ checksEnabled, includePrereleases, automaticPatches }: UpdateStatus): UpdatePreferences {
  return { checksEnabled, includePrereleases, automaticPatches };
}

function CheckSwitches({ status }: { status: UpdateStatus }) {
  const { t } = useTranslation();
  const save = useSaveUpdateSettings();
  const draft = useSettingsDraft({
    snapshot: status,
    fallback: preferencesOf(status),
    valueOf: preferencesOf,
    save: async (preferences) => save.mutateAsync(preferences),
    describeRejection: (error) => t(updateErrorKey(error)),
  });

  return (
    <div className="space-y-4">
      <div className="flex items-start justify-between gap-4">
        <div className="space-y-1">
          <Label htmlFor="update-checks">{t('settings.updates.automatic')}</Label>
          <p className="text-xs text-muted-foreground">
            {status.checksManagedByConfig ? t('settings.updates.managedByConfig') : t('settings.updates.automaticHint')}
          </p>
        </div>
        <Switch
          id="update-checks"
          checked={draft.value.checksEnabled}
          disabled={status.checksManagedByConfig}
          onCheckedChange={(checksEnabled) => { draft.update((current) => ({ ...current, checksEnabled })); }}
        />
      </div>
      <div className="flex items-start justify-between gap-4">
        <Label htmlFor="update-prereleases">{t('settings.updates.prereleases')}</Label>
        <Switch
          id="update-prereleases"
          checked={draft.value.includePrereleases}
          onCheckedChange={(includePrereleases) => { draft.update((current) => ({ ...current, includePrereleases })); }}
        />
      </div>
      <div className="flex items-start justify-between gap-4">
        <div className="space-y-1">
          <Label htmlFor="update-automatic-patches">{t('settings.updates.automaticPatches')}</Label>
          {!status.automaticPatchesSupported && <p className="text-xs text-muted-foreground">{t('settings.needs.selfUpdate')}</p>}
        </div>
        <Switch
          id="update-automatic-patches"
          checked={draft.value.automaticPatches}
          disabled={!status.automaticPatchesSupported}
          onCheckedChange={(automaticPatches) => { draft.update((current) => ({ ...current, automaticPatches })); }}
        />
      </div>
    </div>
  );
}

function LastFailure({ status }: { status: UpdateStatus }) {
  const { t } = useTranslation();
  const failure = status.lastFailure;
  if (failure === null) return null;
  return (
    <Notice variant="error" title={t('updates.failure.rolledBack', { version: failure.toVersion, from: failure.fromVersion })}>
      {failure.databaseRestored ? t('updates.failure.restored') : null}
    </Notice>
  );
}

export default function UpdatesSettings() {
  const { t } = useTranslation();
  const status = useUpdateStatus();
  const check = useCheckForUpdates();
  const [dialogOpen, setDialogOpen] = useState(false);
  useInstalledVersionReload(status.data);
  const current = status.data;
  if (current === undefined) {
    return status.isError ? <Notice variant="error">{t('updates.error.generic')}</Notice> : <SettingsLoading />;
  }
  const release = current.release;
  const busy = isInstalling(current);

  return (
    <SettingsSections>
      <SettingsSection>
        <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-sm">
          <dt className="text-muted-foreground">{t('settings.updates.current')}</dt>
          <dd className="font-mono">{current.currentVersion}</dd>
          {(release !== null || current.lastCheckedAt !== null) && (
            <>
              <dt className="text-muted-foreground">{t('settings.updates.latest')}</dt>
              <dd>
                {release === null ? t('settings.updates.upToDate') : (
                  <span className="flex flex-wrap items-baseline gap-x-3">
                    <span className="font-mono">{release.version}</span>
                    <a href={release.releaseUrl} target="_blank" rel="noreferrer" className="underline">
                      {t('settings.updates.releaseNotes')}
                    </a>
                  </span>
                )}
              </dd>
            </>
          )}
        </dl>
        {release?.critical === true && (
          <Notice variant="error" title={t('updates.banner.critical', { version: release.version })} />
        )}
        <LastFailure status={current} />
        <UpdateProgress status={current} unreachable={status.isError} />
        {release !== null && current.rollout === null && (
          <div className="space-y-3">
            {canUpdateNow(release) && (
              <div>
                <Button
                  disabled={busy}
                  onClick={() => {
                    setDialogOpen(true);
                  }}
                >
                  {t('updates.banner.updateNow')}
                </Button>
              </div>
            )}
            <UpdateInstructions deployment={current.deployment} release={release} />
          </div>
        )}
        {release !== null && (
          <UpdateNowDialog key={release.version} status={current} release={release} open={dialogOpen} onOpenChange={setDialogOpen} />
        )}
      </SettingsSection>
      <ServerUpdates status={current} />
      <SettingsSection>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <CheckSummary status={current} />
          <Button
            variant="secondary"
            disabled={!current.canCheckNow || check.isPending || busy}
            onClick={() => {
              check.mutate(undefined, {
                onError: (error) => {
                  toast({ title: t(updateErrorKey(error)), variant: 'destructive' });
                },
              });
            }}
          >
            {check.isPending && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
            {t('settings.updates.checkNow')}
          </Button>
        </div>
        <CheckSwitches status={current} />
      </SettingsSection>
    </SettingsSections>
  );
}
