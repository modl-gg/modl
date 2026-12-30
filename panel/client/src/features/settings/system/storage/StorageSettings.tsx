import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { checkPassed, useCheckOutcome, type CheckOutcome } from '@/features/settings/save/use-check-outcome';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { usePermissions } from '@/app/session/use-permissions';
import { storageErrorText } from './storage-errors';
import { isS3Complete } from '@/features/settings/system/storage/s3-connection';
import { oldCopyPlaces, storageMove, unfinishedTransfer, type StorageMoveBlocker } from '@/features/settings/system/storage/storage-move';
import { wholeNumberInRange } from '@/lib/whole-number';
import { formatFileSize } from '@/lib/file-utils';
import { StorageUsageBar } from './StorageUsageBar';
import {
  usePatchOperatorLimits,
  useRemoveOldCopies,
  useRetryStorageTransfer,
  useSaveS3Connection,
  useStorageSettings,
  useSwitchStorageBackend,
  useTestS3Connection,
  type OperatorLimitId,
  type OperatorLimitSetting,
  type S3Connection,
  type S3ConnectionDraft,
  type S3TestResult,
  type StorageSettings as StorageSettingsData,
  type StorageTransfer,
} from '@/features/settings/system/operations';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { changedLimitValues, limitDraftsOf, type LimitDrafts } from '../operator-limit-drafts';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';

const LIMIT_GROUPS: readonly (readonly OperatorLimitId[])[] = [
  ['maxUploadMb', 'maxStorageGb'],
  ['backupKeep', 'backupHour'],
];

const S3_FAILURE_CODES: ReadonlySet<string> = new Set([
  'S3_INCOMPLETE',
  'S3_INVALID_ADDRESS',
  'S3_ACCESS_DENIED',
  'S3_BUCKET_NOT_FOUND',
  'S3_WRONG_REGION',
  'S3_UNREACHABLE',
  'S3_NOT_OWNED',
  'S3_FAILED',
]);

function editableLimitsOf(settings: StorageSettingsData): LimitDrafts {
  return limitDraftsOf(settings.limits);
}

function LimitsForm({ settings, canModify }: { settings: StorageSettingsData; canModify: boolean }) {
  const patch = usePatchOperatorLimits();
  const limits = new Map(settings.limits.map((limit) => [limit.id, limit]));
  const draft = useSettingsDraft({
    snapshot: canModify ? settings : undefined,
    fallback: editableLimitsOf(settings),
    valueOf: editableLimitsOf,
    isValid: (drafts) => changedLimitValues(drafts, settings.limits) !== null,
    save: async (drafts, base) => {
      const values = changedLimitValues(drafts, base.limits);
      if (values === null) return null;
      return patch.mutateAsync({ expectedVersion: base.limitsVersion, values });
    },
  });

  return (
    <div className="space-y-5">
      {LIMIT_GROUPS.map((group) => (
        <div key={group.join('-')} className="grid gap-x-6 gap-y-5 sm:grid-cols-2">
          {group.flatMap((id) => {
            const limit = limits.get(id);
            return limit === undefined ? [] : [(
              <LimitField
                key={id}
                limit={limit}
                value={limit.managed ? String(limit.value) : draft.value[id] ?? String(limit.value)}
                disabled={!canModify || limit.managed}
                onChange={(value) => { draft.update((current) => ({ ...current, [id]: value })); }}
              />
            )];
          })}
        </div>
      ))}
    </div>
  );
}

interface LimitFieldProps {
  limit: OperatorLimitSetting;
  value: string;
  disabled: boolean;
  onChange: (value: string) => void;
}

function LimitField({ limit, value, disabled, onChange }: LimitFieldProps) {
  const { t } = useTranslation();
  const invalid = !limit.managed && wholeNumberInRange(value, limit) === null;
  return (
    <Field
      label={t(`settings.storage.limits.${limit.id}.label`)}
      managed={limit.managed ? t('settings.operatorLimits.managedBy', { variable: limit.environmentVariable }) : null}
      error={invalid ? t('settings.storage.invalidNumber', { min: limit.min, max: limit.max }) : null}
    >
      {(control) => (
        <Input
          {...control}
          type="number"
          inputMode="numeric"
          min={limit.min}
          max={limit.max}
          step={1}
          value={value}
          disabled={disabled}
          className={FIELD_WIDTH.number}
          onChange={(event) => { onChange(event.target.value); }}
        />
      )}
    </Field>
  );
}

const S3_FIELDS = ['endpoint', 'region', 'bucket', 'accessKey', 'secretKey', 'publicUrl'] as const;

function draftFrom(connection: S3Connection): S3ConnectionDraft {
  return {
    endpoint: connection.endpoint,
    region: connection.region,
    bucket: connection.bucket,
    accessKey: connection.accessKey,
    secretKey: '',
    publicUrl: connection.publicUrl,
  };
}

function connectionOf(settings: StorageSettingsData): S3ConnectionDraft {
  return draftFrom(settings.s3);
}

interface S3FormProps {
  settings: StorageSettingsData;
  canModify: boolean;
  canSwitch: boolean;
}

function S3Form({ settings, canModify, canSwitch }: S3FormProps) {
  const { t } = useTranslation();
  const test = useTestS3Connection();
  const save = useSaveS3Connection();
  const editable = canModify && !settings.managed;
  const draft = useSettingsDraft({
    snapshot: editable ? settings : undefined,
    fallback: connectionOf(settings),
    valueOf: connectionOf,
    save: async (saving) => {
      const saved = await save.mutateAsync(saving);
      check.carry(JSON.stringify(saving), JSON.stringify(connectionOf(saved)));
      return saved;
    },
  });
  const connection = draft.value;
  const check = useCheckOutcome<S3TestResult>(JSON.stringify(connection));
  const complete = isS3Complete(connection, settings.s3);

  const failureOf = (outcome: CheckOutcome<S3TestResult> | null): string | null => {
    if (outcome === null) return null;
    if (outcome.kind === 'error') return storageErrorText(outcome.error, t, t('settings.storage.testFailed'));
    if (outcome.result.ok) return null;
    return S3_FAILURE_CODES.has(outcome.result.code) ? t(`settings.storage.s3Result.${outcome.result.code}`) : outcome.result.message;
  };
  const failure = failureOf(check.outcome);
  const ownerOnly = useOwnerOnlyHint();

  return (
    <PageForm className="space-y-5">
      {!settings.managed && ownerOnly !== undefined && <p className="text-label text-muted-foreground">{ownerOnly}</p>}
      <div className="grid gap-x-6 gap-y-5 sm:grid-cols-2">
        {S3_FIELDS.map((field) => (
          <Field key={field} label={t(`settings.storage.s3.${field}`)}>
            {(control) => (
              <Input
                {...control}
                type={field === 'secretKey' ? 'password' : 'text'}
                autoComplete="off"
                spellCheck={false}
                value={draft.value[field]}
                disabled={!editable}
                placeholder={field === 'secretKey' && settings.s3.hasSecretKey
                  ? t('settings.storage.s3.secretKeySaved')
                  : t(`settings.storage.s3.${field}Placeholder`)}
                onChange={(event) => { draft.update((current) => ({ ...current, [field]: event.target.value })); }}
              />
            )}
          </Field>
        ))}
      </div>
      {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
      <div className="flex flex-wrap items-center gap-3">
        {editable && (
          <CheckButton
            label={t('settings.storage.testS3')}
            pending={test.isPending}
            disabled={!complete}
            hint={complete || settings.active !== 's3' ? undefined : t('settings.needs.fields')}
            passed={checkPassed(check.outcome, (result) => result.ok)}
            onClick={() => { void check.run(async () => test.mutateAsync(connection)); }}
          />
        )}
        {canSwitch && <SwitchBackend settings={settings} s3Unsaved={draft.isDirty} />}
      </div>
    </PageForm>
  );
}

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

function OldCopies({ settings, canRemove }: { settings: StorageSettingsData; canRemove: boolean }) {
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

  return (
    <div className="space-y-2">
      <p className="text-sm text-muted-foreground">{t(`settings.storage.oldCopies.${places}`)}</p>
      {settings.removingOldCopies && <Notice variant="info" announce>{t('settings.storage.removingOldCopies')}</Notice>}
      {canRemove && !settings.removingOldCopies && !moving && (
        <Button type="button" variant="secondary" disabled={remove.isPending} onClick={() => { void confirmRemove(); }}>
          {t('settings.storage.removeOldCopies')}
        </Button>
      )}
      {confirmation.dialog}
    </div>
  );
}

const MOVE_BLOCKER_KEYS: Readonly<Record<StorageMoveBlocker, { readonly owner: string | null; readonly others: string | null }>> = {
  s3: { owner: 'settings.needs.s3', others: 'settings.needs.s3ByOwner' },
  savedS3: { owner: 'settings.needs.savedS3', others: 'settings.needs.s3ByOwner' },
  oldCopies: { owner: 'settings.needs.oldCopies', others: 'settings.needs.oldCopiesByOwner' },
  removingOldCopies: { owner: null, others: null },
};

function SwitchBackend({ settings, s3Unsaved }: { settings: StorageSettingsData; s3Unsaved: boolean }) {
  const { t } = useTranslation();
  const switchBackend = useSwitchStorageBackend();
  const { isSuperAdmin } = usePermissions();
  const { target, movingBack, blocker } = storageMove(settings, s3Unsaved);
  const blockerKey = blocker === null ? null : MOVE_BLOCKER_KEYS[blocker][isSuperAdmin ? 'owner' : 'others'];
  const labelKey = movingBack ? 'settings.storage.moveBack' : `settings.storage.moveTo.${target}`;
  const confirmation = useConfirmation();

  const confirmSwitch = async () => {
    const confirmed = await confirmation.confirm({
      title: t(labelKey),
      description: t(`settings.storage.moveConfirm.${target}`),
      action: t(labelKey),
    });
    if (!confirmed) return;
    switchBackend.mutate(target, {
      onError: (error) => {
        toast({ title: t('toast.error'), description: storageErrorText(error, t, t('settings.storage.saveFailed')), variant: 'destructive' });
      },
    });
  };

  return (
    <>
      <Button type="button" variant="secondary" disabled={blocker !== null || switchBackend.isPending} onClick={() => { void confirmSwitch(); }}>
        {t(labelKey)}
      </Button>
      {blockerKey !== null && <p className="text-label text-muted-foreground">{t(blockerKey)}</p>}
      {confirmation.dialog}
    </>
  );
}

const StorageSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { isSuperAdmin } = usePermissions();
  const settings = useStorageSettings();
  const { data } = settings;

  if (data === undefined) {
    return <SettingsLoadPlaceholder loads={[settings]} failureMessage={t('settings.storage.loadFailed')} />;
  }

  return (
    <SettingsSections>
      <SettingsSection title={t('settings.storage.whereTitle')}>
        <StorageUsageBar backend={data.active} usedBytes={data.usedBytes} capacityBytes={data.capacityBytes} usage={data.usage} />
        {data.managed && <Notice variant="info">{t('settings.storage.backendManaged')}</Notice>}
        {data.transfer !== null && <TransferStatus transfer={data.transfer} canModify={canModify} />}
        <OldCopies settings={data} canRemove={isSuperAdmin && !data.managed} />
      </SettingsSection>
      <SettingsSection title={t('settings.storage.s3Title')}>
        <S3Form settings={data} canModify={isSuperAdmin} canSwitch={canModify && !data.managed} />
      </SettingsSection>
      <SettingsSection title={t('settings.storage.limitsTitle')}>
        <LimitsForm settings={data} canModify={canModify} />
      </SettingsSection>
    </SettingsSections>
  );
};

export default StorageSettings;
