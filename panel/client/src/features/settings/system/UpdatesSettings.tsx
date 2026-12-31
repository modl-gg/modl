import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Notice } from '@/components/ui/Notice';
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
import { SwitchRow, ValueRow } from '../layout/SettingFields';
import { SettingsPageAction } from '../layout/SettingsPageFrame';
import { SettingsLoading, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { useSettingsDraft } from '../save/use-settings-draft';
import { formatDateWithTime } from '@/lib/time/date-utils';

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
    <>
      <SwitchRow
        id="update-checks"
        label={t('settings.updates.automatic')}
        hint={t(status.checksManagedByConfig ? 'settings.updates.managedByConfig' : 'settings.updates.automaticHint')}
        checked={draft.value.checksEnabled}
        disabled={status.checksManagedByConfig}
        onChange={(checksEnabled) => { draft.update((current) => ({ ...current, checksEnabled })); }}
      />
      <SwitchRow
        id="update-prereleases"
        label={t('settings.updates.prereleases')}
        checked={draft.value.includePrereleases}
        onChange={(includePrereleases) => { draft.update((current) => ({ ...current, includePrereleases })); }}
      />
      <SwitchRow
        id="update-automatic-patches"
        label={t('settings.updates.automaticPatches')}
        hint={status.automaticPatchesSupported ? undefined : t('settings.needs.selfUpdate')}
        checked={draft.value.automaticPatches}
        disabled={!status.automaticPatchesSupported}
        onChange={(automaticPatches) => { draft.update((current) => ({ ...current, automaticPatches })); }}
      />
    </>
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
  const checkFailure = current.lastOutcome === 'succeeded' ? null : current.lastOutcome;

  return (
    <SettingsSections>
      <SettingsPageAction>
        <Button
          variant="secondary"
          className="h-9"
          disabled={!current.canCheckNow || check.isPending || busy}
          onClick={() => {
            check.mutate(undefined, {
              onError: (error) => {
                toast({ title: t(updateErrorKey(error)), variant: 'destructive' });
              },
            });
          }}
        >
          {check.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
          {t('settings.updates.checkNow')}
        </Button>
      </SettingsPageAction>
      <SettingsSection>
        {checkFailure !== null && <Notice variant="warning">{t(`settings.updates.outcome.${checkFailure}`)}</Notice>}
        <dl className="space-y-4">
          <ValueRow label={t('settings.updates.current')}>{current.currentVersion}</ValueRow>
          {(release !== null || current.lastCheckedAt !== null) && (
            <ValueRow label={t('settings.updates.latest')}>
              {release === null ? t('settings.updates.upToDate') : (
                <span className="flex flex-wrap items-baseline gap-x-3">
                  <a href={release.releaseUrl} target="_blank" rel="noreferrer" className="underline underline-offset-2 hover:text-foreground">
                    {t('settings.updates.releaseNotes')}
                  </a>
                  <span className="text-foreground">{release.version}</span>
                </span>
              )}
            </ValueRow>
          )}
          <ValueRow label={t('settings.updates.lastChecked')}>
            {current.lastCheckedAt === null ? t('settings.updates.never') : formatDateWithTime(current.lastCheckedAt)}
          </ValueRow>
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
        <CheckSwitches status={current} />
      </SettingsSection>
    </SettingsSections>
  );
}
