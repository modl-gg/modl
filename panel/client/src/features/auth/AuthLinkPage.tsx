import { useState } from 'react';
import { useLocation } from 'wouter';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/Card';
import { SignInBrand } from '@/app/BrandLogo';
import { StepSlide } from '@/components/ui/Slide';
import { Notice } from '@/components/ui/Notice';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { SecondFactorChallenge } from '@/features/auth/second-factor/SecondFactorChallenge';
import { useAuth } from '@/app/session/use-auth';
import { toSignInChallenge } from '@/features/auth/sign-in';
import { useConsumeLoginLink } from '@/features/auth/account';
import { useCapturedLinkToken } from '@/lib/navigation/use-search-param';
import { apiErrorCode } from '@/api/http-error';
import { loginLinkFailureOf, type LoginLinkFailure } from '@/features/auth/auth-errors';
import { FRAGMENT_LINK } from '@/lib/navigation/token-link';

type LoginLinkState = 'confirm' | 'signing-in' | 'second-factor' | LoginLinkFailure | 'session-lost';

const FAILURE_COPY: Record<Exclude<LoginLinkState, 'confirm' | 'signing-in' | 'second-factor'>, { title: string; description: string }> = {
  expired: { title: 'pages.authLink.expiredTitle', description: 'pages.authLink.expiredDesc' },
  'rate-limited': { title: 'pages.authLink.rateLimitedTitle', description: 'pages.authLink.rateLimitedDesc' },
  unavailable: { title: 'pages.authLink.unavailableTitle', description: 'pages.authLink.unavailableDesc' },
  'session-lost': { title: 'pages.authLink.sessionLostTitle', description: 'pages.authLink.sessionLostDesc' },
};

function LoginLink({ token }: { token: string }) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const { refreshUser, challenge, receiveSignInResponse } = useAuth();
  const { mutateAsync: consumeLoginLink, isPending: isConsumingLink } = useConsumeLoginLink();
  const [state, setState] = useState<LoginLinkState>(token ? 'confirm' : 'expired');

  const signIn = async (loginToken: string) => {
    setState('signing-in');
    try {
      const response = await consumeLoginLink(loginToken);
      if (toSignInChallenge(response) !== null) {
        await receiveSignInResponse(response);
        setState('second-factor');
        return;
      }
    } catch (error) {
      setState(loginLinkFailureOf(apiErrorCode(error)));
      return;
    }
    const signedInUser = await refreshUser().catch(() => null);
    if (!signedInUser) {
      setState('session-lost');
      return;
    }
    navigate('/panel');
  };

  const failure = state === 'signing-in' || state === 'confirm' || state === 'second-factor' ? null : FAILURE_COPY[state];
  const canRetry = state === 'unavailable' || state === 'rate-limited';

  return (
    <div className="min-h-screen flex items-center justify-center bg-background p-4">
      <div className="w-full max-w-md">
        <SignInBrand />
        <Card className="shadow-card">
          <CardHeader>
            <CardTitle>{t('pages.authLink.title')}</CardTitle>
            {state === 'confirm' && <CardDescription>{t('pages.authLink.confirmDesc')}</CardDescription>}
          </CardHeader>
          <CardContent className="overflow-x-clip">
            <StepSlide step={state === 'second-factor' ? 1 : 0}>
              {failure ? (
                <div className="space-y-4">
                  <Notice variant="error" title={t(failure.title)} announce>
                    {t(failure.description)}
                  </Notice>
                  {canRetry && (
                    <Button type="button" className="w-full" onClick={() => { void signIn(token); }} disabled={isConsumingLink}>
                      {t('common.retry')}
                    </Button>
                  )}
                  <Button type="button" variant="secondary" className="w-full" onClick={() => navigate('/panel/auth')}>
                    {t('pages.authLink.signInAnotherWay')}
                  </Button>
                </div>
              ) : state === 'second-factor' ? (
                challenge ? (
                  <SecondFactorChallenge challenge={challenge} onSignedIn={() => navigate('/panel')} />
                ) : (
                  <Button type="button" variant="secondary" className="w-full" onClick={() => navigate('/panel/auth')}>
                    {t('pages.authLink.signInAnotherWay')}
                  </Button>
                )
              ) : state === 'confirm' ? (
                <Button type="button" className="w-full" onClick={() => { void signIn(token); }}>
                  {t('pages.authLink.confirm')}
                </Button>
              ) : (
                <div className="flex justify-center py-6">
                  <LoadingSpinner className="h-6 w-6 text-primary" label={t('pages.authLink.signingIn')} />
                </div>
              )}
            </StepSlide>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}

const AuthLinkPage = () => {
  const token = useCapturedLinkToken(FRAGMENT_LINK);
  return <LoginLink key={token} token={token} />;
};

export default AuthLinkPage;
