import { useTranslation } from 'react-i18next';
import { PageForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { CheckButton } from '@/components/ui/CheckButton';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { usePermissions } from '@/app/session/use-permissions';
import { checkPassed, useCheckOutcome, type CheckOutcome } from '@/features/settings/save/use-check-outcome';
import {
  useSaveS3Connection,
  useSwitchStorageBackend,
  useTestS3Connection,
  type S3Connection,
  type S3ConnectionDraft,
  type S3TestResult,
  type StorageSettings,
} from '@/features/settings/system/operations';
import { SettingRow } from '../../layout/SettingFields';
import { SettingsSection } from '../../layout/SettingsSections';
import { useOwnerOnlyHint } from '../../layout/use-owner-only-hint';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { isS3Complete, keepsSecretKey } from './s3-connection';
import { storageErrorText } from './storage-errors';
import { storageMove, type StorageMoveBlocker } from './storage-move';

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

function connectionOf(settings: StorageSettings): S3ConnectionDraft {
  return draftFrom(settings.s3);
}

const MOVE_BLOCKER_KEYS: Readonly<Record<StorageMoveBlocker, { readonly owner: string | null; readonly others: string | null }>> = {
  s3: { owner: 'settings.needs.s3', others: 'settings.needs.s3ByOwner' },
  savedS3: { owner: 'settings.needs.savedS3', others: 'settings.needs.s3ByOwner' },
  oldCopies: { owner: 'settings.needs.oldCopies', others: 'settings.needs.oldCopiesByOwner' },
  removingOldCopies: { owner: null, others: null },
};

function SwitchBackend({ settings, s3Unsaved }: { settings: StorageSettings; s3Unsaved: boolean }) {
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
    <SettingRow label={t(labelKey)} hint={blockerKey === null ? undefined : t(blockerKey)}>
      <Button type="button" variant="secondary" size="sm" disabled={blocker !== null || switchBackend.isPending} onClick={() => { void confirmSwitch(); }}>
        {t('settings.storage.move')}
      </Button>
      {confirmation.dialog}
    </SettingRow>
  );
}

interface S3ConnectionFormProps {
  settings: StorageSettings;
  canModify: boolean;
  canSwitch: boolean;
}

export function S3ConnectionForm({ settings, canModify, canSwitch }: S3ConnectionFormProps) {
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

  const testButton = editable && (
    <CheckButton
      label={t('settings.storage.testS3')}
      pending={test.isPending}
      lockedReason={complete ? undefined : t('settings.needs.fields')}
      passed={checkPassed(check.outcome, (result) => result.ok)}
      inPageHeader
      onClick={() => { void check.run(async () => test.mutateAsync(connection)); }}
    />
  );

  return (
    <SettingsSection title={t('settings.storage.s3Title')} hint={settings.managed ? undefined : ownerOnly} action={testButton}>
      <PageForm className="space-y-5">
        {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
        {S3_FIELDS.map((field) => (
          <Field key={field} layout="wide" label={t(`settings.storage.s3.${field}`)}>
            {(control) => (
              <Input
                {...control}
                type={field === 'secretKey' ? 'password' : 'text'}
                autoComplete="off"
                spellCheck={false}
                value={connection[field]}
                disabled={!editable}
                placeholder={field === 'secretKey' && keepsSecretKey(connection, settings.s3)
                  ? t('settings.storage.s3.secretKeySaved')
                  : t(`settings.storage.s3.${field}Placeholder`)}
                onChange={(event) => { draft.update((current) => ({ ...current, [field]: event.target.value })); }}
              />
            )}
          </Field>
        ))}
        {canSwitch && <SwitchBackend settings={settings} s3Unsaved={draft.isDirty} />}
      </PageForm>
    </SettingsSection>
  );
}
