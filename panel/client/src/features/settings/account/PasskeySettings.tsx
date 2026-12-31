import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2, Plus } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { ActionForm } from '@/components/ui/ActionForm';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import {
  Dialog,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  EditorDialogContent,
} from '@/components/ui/Dialog';
import { usePasskeysAvailable } from '@/app/use-public-settings';
import { CredentialProofDialog } from '@/features/auth/second-factor/CredentialProofDialog';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { proofKindFor, type ProofFactors } from '@/features/auth/second-factor/reauthentication';
import { authFailureKey } from '@/features/auth/auth-errors';
import { apiErrorCode } from '@/api/http-error';
import { PASSKEY_NAME_MAX_LENGTH } from '@/features/settings/limits';
import {
  classifyPasskeyRegistrationError,
  useDeletePasskey,
  usePasskeyCredentials,
  useRegisterPasskey,
  useRenamePasskey,
  type PasskeyCredential,
} from '@/features/auth/second-factor/use-passkeys';
import { formatDateOnly } from '@/lib/time/date-utils';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';

interface PasskeySettingsProps {
  readonly security: ProofFactors;
}

interface AddPasskeyDialogProps extends PasskeySettingsProps {
  readonly onClose: () => void;
}

function AddPasskeyDialog({ security, onClose }: AddPasskeyDialogProps) {
  const { t } = useTranslation();
  const registerPasskey = useRegisterPasskey();
  const [name, setName] = useState('');
  const [adding, setAdding] = useState(false);

  const { run, request: proofRequest } = useCredentialProof((error) => {
    switch (classifyPasskeyRegistrationError(error)) {
      case 'cancelled':
        return;
      case 'not-started':
        toast({
          title: t('toast.error'),
          description: t(authFailureKey(apiErrorCode(error), 'settings.passkey.startRegistrationFailed')),
          variant: 'destructive',
        });
        return;
      case 'failed':
        toast({ title: t('toast.error'), description: t('settings.passkey.registrationCancelledOrFailed'), variant: 'destructive' });
    }
  });

  const add = async () => {
    setAdding(true);
    const added = await run(proofKindFor('add-credential', security), async (proof) => {
      await registerPasskey.mutateAsync({ name: name.trim() || t('settings.passkey.defaultPasskeyName'), proof });
    });
    setAdding(false);
    if (added) onClose();
  };

  return (
    <>
      <Dialog open onOpenChange={(open) => { if (!open && !adding) onClose(); }}>
        <EditorDialogContent aria-describedby={undefined}>
          <ActionForm className="space-y-4" action={{ submit: () => { void add(); }, canSubmit: !adding }}>
            <DialogHeader>
              <DialogTitle>{t('settings.passkey.nameYourPasskey')}</DialogTitle>
            </DialogHeader>
            <Input
              value={name}
              maxLength={PASSKEY_NAME_MAX_LENGTH}
              onChange={(event) => { setName(event.target.value); }}
              placeholder={t('settings.passkey.passkeyNamePlaceholder')}
              aria-label={t('settings.passkey.nameYourPasskey')}
            />
            <DialogFooter>
              <Button type="button" variant="secondary" disabled={adding} onClick={onClose}>{t('common.cancel')}</Button>
              <Button type="submit" disabled={adding}>
                {adding && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                {t('common.save')}
              </Button>
            </DialogFooter>
          </ActionForm>
        </EditorDialogContent>
      </Dialog>
      <CredentialProofDialog request={proofRequest} />
    </>
  );
}

interface RenamePasskeyDialogProps {
  readonly credential: PasskeyCredential;
  readonly onClose: () => void;
}

function RenamePasskeyDialog({ credential, onClose }: RenamePasskeyDialogProps) {
  const { t } = useTranslation();
  const renamePasskey = useRenamePasskey();
  const [typedName, setTypedName] = useState(credential.name);
  const name = typedName.trim();

  const rename = () => {
    renamePasskey.mutate({ credentialId: credential.id, name }, {
      onSuccess: onClose,
      onError: (error) => {
        toast({
          title: t('toast.error'),
          description: t(authFailureKey(apiErrorCode(error), 'settings.passkey.renameFailed')),
          variant: 'destructive',
        });
      },
    });
  };

  const canSubmit = name !== '' && !renamePasskey.isPending;

  return (
    <Dialog open onOpenChange={(open) => { if (!open && !renamePasskey.isPending) onClose(); }}>
      <EditorDialogContent aria-describedby={undefined}>
        <ActionForm className="space-y-4" action={{ submit: rename, canSubmit }}>
          <DialogHeader>
            <DialogTitle>{t('settings.passkey.renamePasskey')}</DialogTitle>
          </DialogHeader>
          <Input
            value={typedName}
            maxLength={PASSKEY_NAME_MAX_LENGTH}
            aria-label={t('settings.passkey.renamePasskey')}
            onChange={(event) => { setTypedName(event.target.value); }}
          />
          <DialogFooter>
            <Button type="button" variant="secondary" disabled={renamePasskey.isPending} onClick={onClose}>{t('common.cancel')}</Button>
            <Button type="submit" disabled={!canSubmit}>{t('settings.passkey.rename')}</Button>
          </DialogFooter>
        </ActionForm>
      </EditorDialogContent>
    </Dialog>
  );
}

const PasskeyManager = ({ security }: PasskeySettingsProps) => {
  const { t } = useTranslation();
  const credentials = usePasskeyCredentials();
  const deletePasskey = useDeletePasskey();
  const confirmation = useConfirmation();
  const [adding, setAdding] = useState(false);
  const [renameTarget, setRenameTarget] = useState<PasskeyCredential | null>(null);

  const { run: runRemoval, request: removalProofRequest } = useCredentialProof((error) => {
    const key = authFailureKey(apiErrorCode(error), 'settings.passkey.removeFailed');
    toast({ title: t('toast.error'), description: t(key), variant: 'destructive' });
  });

  const remove = async ({ id: credentialId, name }: PasskeyCredential) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.passkey.removePasskey'),
      description: t('settings.passkey.removePasskeyConfirm', { name }),
      action: t('common.remove'),
      destructive: true,
    });
    if (!confirmed) return;
    await runRemoval(proofKindFor('remove-credential', security), async (proof) => {
      await deletePasskey.mutateAsync({ credentialId, proof });
    });
  };

  const formatDate = (date: string | null) => (date === null || date === '' ? t('settings.passkey.never') : formatDateOnly(date));

  const renderCredentials = () => {
    if (credentials.data === undefined) return <div className="py-4"><SettingsLoadPlaceholder loads={[credentials]} /></div>;
    if (credentials.data.length === 0) return <p className="py-4 text-sm text-muted-foreground">{t('settings.passkey.noPasskeys')}</p>;
    return (
      <ListRows>
        {credentials.data.map((credential) => {
          const rename = () => { setRenameTarget(credential); };
          return (
            <ListRow
              key={credential.id}
              title={credential.name}
              description={`${t('settings.passkey.addedDate', { date: formatDate(credential.createdAt) })} · ${t('settings.passkey.lastUsed', { date: formatDate(credential.lastUsedAt) })}`}
              onOpen={rename}
              actions={(
                <>
                  <IconAction variant="secondary" icon={PencilSolid} label={t('settings.passkey.renamePasskey')} onClick={rename} />
                  <IconAction variant="secondary" icon={TrashSolid} label={t('settings.passkey.removePasskey')} destructive onClick={() => { void remove(credential); }} />
                </>
              )}
            />
          );
        })}
      </ListRows>
    );
  };

  return (
    <ListGroup
      title={t('settings.passkey.passkeys')}
      count={credentials.data?.length}
      actions={<IconAction variant="secondary" icon={Plus} label={t('settings.passkey.addPasskey')} onClick={() => { setAdding(true); }} />}
    >
      {renderCredentials()}
      {adding && <AddPasskeyDialog security={security} onClose={() => { setAdding(false); }} />}
      {renameTarget !== null && <RenamePasskeyDialog credential={renameTarget} onClose={() => { setRenameTarget(null); }} />}
      {confirmation.dialog}
      <CredentialProofDialog request={removalProofRequest} />
    </ListGroup>
  );
};

const PasskeySettings = ({ security }: PasskeySettingsProps) => (usePasskeysAvailable() ? <PasskeyManager security={security} /> : null);

export default PasskeySettings;
