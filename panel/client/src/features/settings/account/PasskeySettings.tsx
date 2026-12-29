import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Pencil, Plus, Trash2, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { ActionForm } from '@/components/ui/ActionForm';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { toast } from '@/components/ui/use-toast';
import {
  Dialog,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  EditorDialogContent,
} from '@/components/ui/Dialog';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/AlertDialog';
import { usePasskeysAvailable } from '@/app/use-public-settings';
import { CredentialProofDialog } from '@/features/auth/second-factor/CredentialProofDialog';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { proofKindFor, type ProofFactors } from '@/features/auth/second-factor/reauthentication';
import { authFailureKey } from '@/features/auth/auth-errors';
import { apiErrorCode, describeError } from '@/api/http-error';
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
  const [adding, setAdding] = useState(false);
  const [renameTarget, setRenameTarget] = useState<PasskeyCredential | null>(null);
  const [deleteDialogOpen, setDeleteDialogOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<PasskeyCredential | null>(null);

  const { run: runRemoval, request: removalProofRequest } = useCredentialProof((error) => {
    const key = authFailureKey(apiErrorCode(error), 'settings.passkey.removeFailed');
    toast({ title: t('toast.error'), description: t(key), variant: 'destructive' });
  });

  const handleDelete = () => {
    if (!deleteTarget) return;

    const credentialId = deleteTarget.id;
    setDeleteDialogOpen(false);
    setDeleteTarget(null);
    void runRemoval(proofKindFor('remove-credential', security), async (proof) => {
      await deletePasskey.mutateAsync({ credentialId, proof });
    });
  };

  const formatDate = (dateStr: string | null) => {
    if (!dateStr) return t('settings.passkey.never');
    return formatDateOnly(dateStr);
  };

  const renderCredentials = () => {
    if (credentials.isLoadingError) {
      return (
        <LoadFailure
          message={describeError(credentials.error, t('common.unknownError'))}
          retrying={credentials.isFetching}
          onRetry={() => { void credentials.refetch(); }}
        />
      );
    }
    if (credentials.data === undefined) return <Loader2 className="h-5 w-5 animate-spin text-muted-foreground" aria-hidden="true" />;
    if (credentials.data.length === 0) return <p className="text-sm text-muted-foreground">{t('settings.passkey.noPasskeys')}</p>;
    return (
      <div className="space-y-2">
        {credentials.data.map((cred) => (
          <div key={cred.id} className="flex items-center justify-between gap-3 rounded-md border px-3 py-2">
            <div className="min-w-0">
              <p className="text-sm font-medium truncate">{cred.name}</p>
              <p className="text-xs text-muted-foreground">
                {t('settings.passkey.addedDate', { date: formatDate(cred.createdAt) })} · {t('settings.passkey.lastUsed', { date: formatDate(cred.lastUsedAt) })}
              </p>
            </div>
            <div className="flex items-center gap-1">
              <IconAction icon={Pencil} label={t('settings.passkey.renamePasskey')} onClick={() => { setRenameTarget(cred); }} />
              <IconAction
                icon={Trash2}
                label={t('settings.passkey.removePasskey')}
                destructive
                onClick={() => {
                  setDeleteTarget(cred);
                  setDeleteDialogOpen(true);
                }}
              />
            </div>
          </div>
        ))}
      </div>
    );
  };

  return (
    <section className="space-y-3">
      <div className="flex items-center justify-between gap-4">
        <h3 className="text-label font-semibold">{t('settings.passkey.passkeys')}</h3>
        <IconAction icon={Plus} label={t('settings.passkey.addPasskey')} onClick={() => { setAdding(true); }} />
      </div>

      {renderCredentials()}

      {adding && <AddPasskeyDialog security={security} onClose={() => { setAdding(false); }} />}
      {renameTarget !== null && <RenamePasskeyDialog credential={renameTarget} onClose={() => { setRenameTarget(null); }} />}

      <AlertDialog open={deleteDialogOpen} onOpenChange={setDeleteDialogOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('settings.passkey.removePasskey')}</AlertDialogTitle>
            <AlertDialogDescription>
              {t('settings.passkey.removePasskeyConfirm', { name: deleteTarget?.name })}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('common.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={handleDelete} className="bg-destructive text-destructive-foreground hover:bg-destructive/90">{t('common.remove')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
      <CredentialProofDialog request={removalProofRequest} />
    </section>
  );
};

const PasskeySettings = ({ security }: PasskeySettingsProps) => (usePasskeysAvailable() ? <PasskeyManager security={security} /> : null);

export default PasskeySettings;
