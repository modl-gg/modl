import { useRef, useState, type ReactNode, type RefObject } from 'react';
import { useTranslation } from 'react-i18next';
import { useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { Notice } from '@/components/ui/Notice';
import { TrashSolid } from '@/components/ui/solid-icons';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { CredentialProofDialog } from '@/features/auth/second-factor/CredentialProofDialog';
import { RecoveryCodesPanel } from '@/features/auth/second-factor/RecoveryCodesPanel';
import { TotpSetupForm } from '@/features/auth/second-factor/TotpSetupForm';
import {
  ACCOUNT_SECURITY_QUERY_KEY,
  SIGN_IN_SETTINGS_QUERY_KEY,
  useDisableTotp,
  useRegenerateRecoveryCodes,
  type AccountSecurity,
} from '@/features/auth/sign-in';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { authenticatorOperation, proofKindFor } from '@/features/auth/second-factor/reauthentication';
import { useTotpEnrollment } from '@/features/auth/second-factor/use-totp-enrollment';
import { SettingRow } from '../layout/SettingFields';

interface AuthenticatorDialogProps {
  title: string;
  returnFocusTo: RefObject<HTMLButtonElement | null>;
  onClose?: (() => void) | undefined;
  children: ReactNode;
}

function AuthenticatorDialog({ title, returnFocusTo, onClose, children }: AuthenticatorDialogProps) {
  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose?.(); }}>
      <EditorDialogContent
        className="max-h-dvh max-w-md overflow-y-auto"
        closable={onClose !== undefined}
        aria-describedby={undefined}
        onCloseAutoFocus={(event) => {
          event.preventDefault();
          returnFocusTo.current?.focus();
        }}
      >
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        {children}
      </EditorDialogContent>
    </Dialog>
  );
}

interface EnabledAuthenticatorActionsProps {
  security: AccountSecurity;
  onChanged: () => void;
  onFailure: (failure: string | null) => void;
}

function EnabledAuthenticatorActions({ security, onChanged, onFailure }: EnabledAuthenticatorActionsProps) {
  const { t } = useTranslation();
  const failureMessage = useAuthFailureMessage();
  const disable = useDisableTotp();
  const regenerate = useRegenerateRecoveryCodes();
  const confirmation = useConfirmation();
  const [codes, setCodes] = useState<readonly string[] | null>(null);
  const renewRef = useRef<HTMLButtonElement>(null);
  const { run, request } = useCredentialProof((error) => { onFailure(failureMessage(error)); });
  const proofKind = proofKindFor('manage-totp', security);

  const turnOff = async () => {
    onFailure(null);
    const confirmed = await confirmation.confirm({
      title: t('settings.authenticator.disable'),
      description: t('settings.authenticator.disableConfirm'),
      action: t('settings.authenticator.disable'),
      destructive: true,
    });
    if (!confirmed) return;
    await run(proofKind, async (proof) => {
      await disable.mutateAsync(proof);
    });
  };

  const renewCodes = async () => {
    onFailure(null);
    await run(proofKind, async (proof) => {
      setCodes(await regenerate.mutateAsync(proof));
    });
  };

  return (
    <>
      <Button ref={renewRef} type="button" size="sm" variant="secondary" disabled={regenerate.isPending} onClick={() => { void renewCodes(); }}>
        {t('settings.authenticator.regenerate')}
      </Button>
      <IconAction
        variant="secondary"
        icon={TrashSolid}
        label={t('settings.authenticator.disable')}
        destructive
        disabled={disable.isPending}
        onClick={() => { void turnOff(); }}
      />
      {codes !== null && (
        <AuthenticatorDialog title={t('settings.authenticator.codesTitle')} returnFocusTo={renewRef}>
          <RecoveryCodesPanel codes={codes} onSaved={() => { setCodes(null); onChanged(); }} />
        </AuthenticatorDialog>
      )}
      {confirmation.dialog}
      <CredentialProofDialog request={request} />
    </>
  );
}

export function AuthenticatorRow({ security }: { security: AccountSecurity }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const startRef = useRef<HTMLButtonElement>(null);
  const [actionFailure, setActionFailure] = useState<string | null>(null);
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ACCOUNT_SECURITY_QUERY_KEY });
    void queryClient.invalidateQueries({ queryKey: SIGN_IN_SETTINGS_QUERY_KEY });
  };
  const enrollment = useTotpEnrollment(proofKindFor(authenticatorOperation(security), security), refresh);
  const { pending, codes } = enrollment;
  const failure = actionFailure ?? (pending === null ? enrollment.failure : null);

  const start = () => {
    setActionFailure(null);
    void enrollment.begin();
  };

  return (
    <>
      <SettingRow
        label={t('settings.authenticator.title')}
        hint={security.totpEnabled ? t('settings.authenticator.codesRemaining', { count: security.recoveryCodesRemaining }) : undefined}
      >
        <Button ref={startRef} type="button" size="sm" variant="secondary" disabled={enrollment.starting} onClick={start}>
          {t(security.totpEnabled ? 'settings.authenticator.replace' : 'settings.authenticator.enable')}
        </Button>
        {security.totpEnabled && <EnabledAuthenticatorActions security={security} onChanged={refresh} onFailure={setActionFailure} />}
      </SettingRow>
      {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
      {pending !== null && (
        <AuthenticatorDialog
          title={t(codes === null ? 'settings.authenticator.title' : 'settings.authenticator.codesTitle')}
          returnFocusTo={startRef}
          onClose={codes === null && !enrollment.confirming ? enrollment.cancel : undefined}
        >
          {codes === null ? (
            <TotpSetupForm
              enrollment={pending}
              failure={enrollment.failure}
              confirming={enrollment.confirming}
              onConfirm={(code) => { void enrollment.finish(code); }}
              onCancel={enrollment.cancel}
            />
          ) : (
            <RecoveryCodesPanel codes={codes} onSaved={enrollment.close} />
          )}
        </AuthenticatorDialog>
      )}
      <CredentialProofDialog request={enrollment.proofRequest} />
    </>
  );
}
