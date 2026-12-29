import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/Card';
import { SignInBrand } from '@/app/BrandLogo';
import { Notice } from '@/components/ui/Notice';
import { useAuth } from '@/app/session/use-auth';
import { useRegisterPasskey } from '@/features/auth/second-factor/use-passkeys';
import { useAccountSecurity } from '@/features/auth/sign-in';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { proofKindFor, type ProofFactors } from '@/features/auth/second-factor/reauthentication';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { usePasskeySignIn } from '@/features/auth/second-factor/use-passkey-sign-in';
import { usePasskeysAvailable } from '@/app/use-public-settings';
import { isWebAuthnCancellation } from '@/features/auth/second-factor/webauthn';
import { CredentialProofDialog } from './CredentialProofDialog';
import { TotpEnrollment } from './TotpEnrollment';

function useContinueWithFullAccess(): () => void {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries();
  };
}

function EnrollmentOptions({ factors }: { factors: ProofFactors }) {
  const { t } = useTranslation();
  const proofKind = proofKindFor('add-credential', factors);
  const proceed = useContinueWithFullAccess();
  const failureMessage = useAuthFailureMessage();
  const registerPasskey = useRegisterPasskey();
  const passkeysAvailable = usePasskeysAvailable();
  const [failure, setFailure] = useState<string | null>(null);
  const { run, request } = useCredentialProof((error) => {
    if (!isWebAuthnCancellation(error)) setFailure(failureMessage(error));
  });

  const addPasskey = async () => {
    setFailure(null);
    await run(proofKind, async (proof) => {
      await registerPasskey.mutateAsync({ name: '', proof });
      proceed();
    });
  };

  return (
    <div className="space-y-4">
      <TotpEnrollment proofKind={proofKind} startLabel={t('settings.authenticator.enable')} onDone={proceed} />
      {passkeysAvailable ? (
        <Button type="button" variant="secondary" onClick={() => { void addPasskey(); }} disabled={registerPasskey.isPending}>
          {t('pages.secondFactor.usePasskey')}
        </Button>
      ) : (
        <Notice variant="info">{t('pages.secondFactor.passkeyNeedsPanelDomain')}</Notice>
      )}
      {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
      <CredentialProofDialog request={request} />
    </div>
  );
}

function Enrollment() {
  const { data: security, isError, refetch } = useAccountSecurity();
  const { t } = useTranslation();

  if (security !== undefined) return <EnrollmentOptions factors={security} />;
  if (isError) {
    return (
      <Notice variant="error" announce>
        {t('common.unknownError')}{' '}
        <Button type="button" variant="link" className="h-auto p-0" onClick={() => { void refetch(); }}>{t('common.retry')}</Button>
      </Notice>
    );
  }
  return <LoadingSpinner className="mx-auto h-6 w-6 text-muted-foreground" />;
}

function VerificationOptions() {
  const { t } = useTranslation();
  const proceed = useContinueWithFullAccess();
  const passkey = usePasskeySignIn(proceed);
  const passkeysAvailable = usePasskeysAvailable();

  if (!passkeysAvailable) return <Notice variant="info">{t('pages.secondFactor.passkeyNeedsPanelDomain')}</Notice>;

  return (
    <Button type="button" className="w-full" disabled={passkey.pending} onClick={() => { void passkey.signIn(); }}>
      {t('pages.secondFactor.usePasskey')}
    </Button>
  );
}

export function SecondFactorGate() {
  const { t } = useTranslation();
  const { user, logout } = useAuth();
  const enrolling = user?.secondFactor === 'enrollment-required';

  return (
    <main className="flex min-h-screen items-center justify-center bg-background p-4">
      <div className="w-full max-w-md">
        <SignInBrand />
        <Card className="shadow-card">
          <CardHeader>
            <CardTitle>
              <h1>{t(enrolling ? 'pages.secondFactor.enrollTitle' : 'pages.secondFactor.verifyTitle')}</h1>
            </CardTitle>
            <CardDescription>{t(enrolling ? 'pages.secondFactor.enrollDesc' : 'pages.secondFactor.verifyDesc')}</CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            {enrolling ? <Enrollment /> : <VerificationOptions />}
            <Button type="button" variant="ghost" className="w-full" onClick={logout}>{t('pages.secondFactor.signOut')}</Button>
          </CardContent>
        </Card>
      </div>
    </main>
  );
}
