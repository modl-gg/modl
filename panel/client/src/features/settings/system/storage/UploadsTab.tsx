import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Notice } from '@/components/ui/Notice';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { usePermissions } from '@/app/session/use-permissions';
import {
  useRemoveOldCopies,
  useRetryStorageTransfer,
  type OperatorLimitId,
  type StorageSettings,
  type StorageTransfer,
} from '@/features/settings/system/operations';
import { formatFileSize } from '@/lib/file-utils';
import { SettingRow } from '../../layout/SettingFields';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { LimitFields } from './LimitFields';
import { S3ConnectionForm } from './S3ConnectionForm';
import { StorageUsageBar } from './StorageUsageBar';
import { storageErrorText } from './storage-errors';
import { oldCopyPlaces, unfinishedTransfer } from './storage-move';
import type { LimitsDraft } from './use-limits-draft';

export const UPLOAD_LIMITS: readonly OperatorLimitId[] = ['maxUploadMb', 'maxStorageGb', 'maxVisitorGb'];

function TransferStatus({ transfer, canModify }: { transfer: StorageTransfer; canModify: boolean }) {
  const { t } = useTranslation();
  const retry = useRetryStorageTransfer();
  const progress = {
    copied: transfer.copiedObjects,
    size: formatFileSize(transfer.copiedBytes),
    skipped: transfer.skippedObjects,
  };

  switch (transfer.state) {
    case 'running':
      return <Notice variant="info">{t(`settings.storage.transferRunning.${transfer.target}`, { ...progress, failed: transfer.failedObjects })}</Notice>;
    case 'done':
      return <Notice variant="success">{t(`settings.storage.transferDone.${transfer.target}`, progress)}</Notice>;
    case 'failed':
      return (
        <div className="space-y-2">
          <Notice variant="error" announce>
            {t(`settings.storage.transferFailed.${transfer.target}`, { count: transfer.failedObjects, error: transfer.lastError })}
          </Notice>
          {canModify && (
            <Button
              type="button"
              variant="secondary"
              size="sm"
              disabled={retry.isPending}
              onClick={() => {
                retry.mutate(undefined, {
                  onError: (error) => {
                    toast({ title: t('toast.error'), description: storageErrorText(error, t, t('settings.storage.saveFailed')), variant: 'destructive' });
                  },
                });
              }}
            >
              {t('settings.storage.retryTransfer')}
            </Button>
          )}
        </div>
      );
  }
}

function OldCopies({ settings, canRemove }: { settings: StorageSettings; canRemove: boolean }) {
  const { t } = useTranslation();
  const remove = useRemoveOldCopies();
  const confirmation = useConfirmation();
  const places = oldCopyPlaces(settings.oldCopies);
  if (places === null) return null;
  const moving = unfinishedTransfer(settings.transfer) !== null;

  const confirmRemove = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.storage.removeOldCopies'),
      description: t(`settings.storage.removeOldCopiesConfirm.${places}`),
      action: t('settings.storage.removeOldCopies'),
      destructive: true,
    });
    if (!confirmed) return;
    remove.mutate(undefined, {
      onError: (error) => {
        toast({ title: t('toast.error'), description: storageErrorText(error, t, t('settings.storage.saveFailed')), variant: 'destructive' });
      },
    });
  };

  const removable = canRemove && !settings.removingOldCopies && !moving;

  return (
    <>
      {settings.removingOldCopies && <Notice variant="info" announce>{t('settings.storage.removingOldCopies')}</Notice>}
      <SettingRow label={t(`settings.storage.oldCopies.${places}`)}>
        {removable && (
          <Button type="button" variant="secondary" size="sm" disabled={remove.isPending} onClick={() => { void confirmRemove(); }}>
            {t('settings.storage.removeOldCopies')}
          </Button>
        )}
      </SettingRow>
      {confirmation.dialog}
    </>
  );
}

interface UploadsTabProps {
  settings: StorageSettings;
  limits: LimitsDraft;
}

export function UploadsTab({ settings, limits }: UploadsTabProps) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { isSuperAdmin } = usePermissions();

  return (
    <SettingsSections>
      <SettingsSection title={t('settings.storage.whereTitle')}>
        <StorageUsageBar backend={settings.active} usedBytes={settings.usedBytes} capacityBytes={settings.capacityBytes} usage={settings.usage} />
        {settings.managed && <Notice variant="info">{t('settings.storage.backendManaged')}</Notice>}
        {settings.transfer !== null && <TransferStatus transfer={settings.transfer} canModify={canModify} />}
        <OldCopies settings={settings} canRemove={isSuperAdmin && !settings.managed} />
      </SettingsSection>
      <S3ConnectionForm settings={settings} canModify={isSuperAdmin} canSwitch={canModify && !settings.managed} />
      <SettingsSection title={t('settings.storage.limitsTitle')}>
        <LimitFields ids={UPLOAD_LIMITS} draft={limits} disabled={!canModify} />
      </SettingsSection>
    </SettingsSections>
  );
}
