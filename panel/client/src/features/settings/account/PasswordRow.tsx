import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Notice } from '@/components/ui/Notice';
import { CredentialProofDialog } from '@/features/auth/second-factor/CredentialProofDialog';
import { NewPasswordFields } from '@/features/auth/password/NewPasswordFields';
import { useSetPassword, type AccountSecurity } from '@/features/auth/sign-in';
import { useAuth } from '@/app/session/use-auth';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { passwordOperation, proofKindFor } from '@/features/auth/second-factor/reauthentication';
import { useNewPassword } from '@/features/auth/password/use-new-password';
import { toast } from '@/components/ui/use-toast';
import { SettingRow } from '../layout/SettingFields';

interface PasswordDialogProps {
  title: string;
  security: AccountSecurity;
  onClose: () => void;
}

function PasswordDialog({ title, security, onClose }: PasswordDialogProps) {
  const { t } = useTranslation();
  const { user } = useAuth();
  const failureMessage = useAuthFailureMessage();
  const savePassword = useSetPassword();
  const newPassword = useNewPassword();
  const [failure, setFailure] = useState<string | null>(null);
  const { run, request } = useCredentialProof((error) => { setFailure(failureMessage(error)); });

  const save = async () => {
    setFailure(null);
    await run(proofKindFor(passwordOperation(security), security), async (proof) => {
      await savePassword.mutateAsync({ newPassword: newPassword.password, proof });
      toast({ title: t('settings.password.saved') });
      onClose();
    });
  };

  return (
    <>
      <Dialog open onOpenChange={(open) => { if (!open && !savePassword.isPending) onClose(); }}>
        <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
          <form
            className="space-y-4"
            onSubmit={(event) => {
              event.preventDefault();
              void save();
            }}
          >
            <DialogHeader>
              <DialogTitle>{title}</DialogTitle>
            </DialogHeader>
            <NewPasswordFields control={newPassword.fields} account={user?.email} />
            {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
            <DialogFooter>
              <Button type="button" variant="secondary" disabled={savePassword.isPending} onClick={onClose}>{t('common.cancel')}</Button>
              <Button type="submit" disabled={savePassword.isPending || !newPassword.ready}>{t('common.save')}</Button>
            </DialogFooter>
          </form>
        </EditorDialogContent>
      </Dialog>
      <CredentialProofDialog request={request} />
    </>
  );
}

export function PasswordRow({ security }: { security: AccountSecurity }) {
  const { t } = useTranslation();
  const [editing, setEditing] = useState(false);
  const action = t(security.hasPassword ? 'settings.password.change' : 'settings.password.set');

  return (
    <>
      <SettingRow label={t('settings.password.title')} hint={security.method === 'password' ? undefined : t('settings.password.inactive')}>
        <Button type="button" size="sm" variant="secondary" onClick={() => { setEditing(true); }}>{action}</Button>
      </SettingRow>
      {editing && <PasswordDialog title={action} security={security} onClose={() => { setEditing(false); }} />}
    </>
  );
}
