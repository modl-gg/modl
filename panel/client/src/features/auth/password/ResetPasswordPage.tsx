import { useTranslation } from 'react-i18next';
import { Link } from 'wouter';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card';
import { SignInBrand } from '@/app/BrandLogo';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Notice } from '@/components/ui/Notice';
import { NewPasswordFields } from '@/features/auth/password/NewPasswordFields';
import { usePasswordResetInspection, useResetPassword } from '@/features/auth/sign-in';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useNewPassword } from '@/features/auth/password/use-new-password';
import { useCapturedLinkToken } from '@/lib/navigation/use-search-param';
import { authFailureOf } from '@/features/auth/auth-errors';
import { apiErrorCode } from '@/api/http-error';
import { PANEL_SIGN_IN_PATH } from '@/lib/navigation/return-path';
import { FRAGMENT_LINK } from '@/lib/navigation/token-link';

function ResetPasswordForm({ token }: { token: string }) {
  const { t } = useTranslation();
  const failureMessage = useAuthFailureMessage();
  const inspection = usePasswordResetInspection(token);
  const reset = useResetPassword();
  const newPassword = useNewPassword();

  if (reset.isSuccess) {
    return (
      <div className="space-y-4">
        <Notice variant="success" announce>{t('pages.resetPassword.done')}</Notice>
        <Button asChild className="w-full">
          <Link href={PANEL_SIGN_IN_PATH}>{t('auth.signIn')}</Link>
        </Button>
      </div>
    );
  }

  if (inspection.isError) {
    return <Notice variant="error" announce>{failureMessage(inspection.error)}</Notice>;
  }

  if (!inspection.data) {
    return <LoadingSpinner className="h-6 w-6 text-primary" />;
  }

  if (reset.isError && authFailureOf(apiErrorCode(reset.error)) === 'reset-link-invalid') {
    return <Notice variant="error" announce>{t('pages.resetPassword.invalid')}</Notice>;
  }

  return (
    <form
      className="space-y-4"
      onSubmit={(event) => {
        event.preventDefault();
        reset.mutate({ token, password: newPassword.password });
      }}
    >
      <p className="break-all text-sm text-muted-foreground">{t('pages.resetPassword.account', { email: inspection.data.email })}</p>
      <NewPasswordFields control={newPassword.fields} account={inspection.data.email} />
      {reset.isError && <Notice variant="error" announce>{failureMessage(reset.error)}</Notice>}
      <Button type="submit" className="w-full" disabled={reset.isPending || !newPassword.ready}>
        {t('pages.resetPassword.submit')}
      </Button>
    </form>
  );
}

const ResetPasswordPage = () => {
  const { t } = useTranslation();
  const token = useCapturedLinkToken(FRAGMENT_LINK);

  return (
    <div className="flex min-h-screen items-center justify-center bg-background p-4">
      <div className="w-full max-w-md">
        <SignInBrand />
        <Card className="shadow-card">
          <CardHeader>
            <CardTitle>
              <h1>{t('pages.resetPassword.title')}</h1>
            </CardTitle>
          </CardHeader>
          <CardContent>
            {token === '' ? <Notice variant="error">{t('pages.resetPassword.invalid')}</Notice> : <ResetPasswordForm key={token} token={token} />}
          </CardContent>
        </Card>
      </div>
    </div>
  );
};

export default ResetPasswordPage;
