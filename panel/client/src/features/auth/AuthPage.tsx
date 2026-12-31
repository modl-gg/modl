import { useState, useEffect, useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useSearch } from 'wouter';
import { z } from '@/lib/zod';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { Loader2 } from 'lucide-react';
import { useAuth } from '@/app/session/use-auth';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { usePasskeysAvailable, usePublicSettings } from '@/app/use-public-settings';
import { useSetupStatus } from '@/features/setup/setup';
import { PANEL_HOME_PATH, readReturnPath } from '@/lib/navigation/return-path';
import { setupPath } from '@/features/setup/setup-steps';
import { Notice } from '@/components/ui/Notice';
import { SignInBrand } from '@/app/BrandLogo';
import { EmailCodeInput } from '@/features/auth/EmailCodeInput';
import { PasswordLoginForm } from '@/features/auth/PasswordLoginForm';
import { SecondFactorChallenge } from '@/features/auth/second-factor/SecondFactorChallenge';
import { authFailureOf } from '@/features/auth/auth-errors';
import { signInEmail } from '@/features/auth/form-schemas';
import { apiErrorCode } from '@/api/http-error';

import { Button } from "@/components/ui/Button";
import { Input } from "@/components/ui/Input";
import { StepSlide } from "@/components/ui/Slide";
import {
  Form,
  FormControl,
  FormDescription,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from "@/components/ui/Form";
import {
  Card,
  CardContent,
} from "@/components/ui/Card";
import { codeDeliveryHintKey } from '@/features/auth/code-delivery';

interface LoginFormValues {
  email: string;
  code: string;
}

const LOGIN_STEPS = ['email', 'verification'] as const;
type LoginStep = (typeof LOGIN_STEPS)[number];

const AuthPage = () => {
  const [, setLocation] = useLocation();
  const { t } = useTranslation();
  const { data: publicSettings } = usePublicSettings();
  const { data: setupStatus } = useSetupStatus();
  const setupPhase = setupStatus?.phase;
  const search = useSearch();
  const landingPath = readReturnPath(search) ?? PANEL_HOME_PATH;
  const passkeysAvailable = usePasskeysAvailable();
  const emailDelivery = publicSettings?.emailDelivery === true;
  const [loginStep, setLoginStep] = useState<LoginStep>('email');
  const [focusedField, setFocusedField] = useState<keyof LoginFormValues | null>(null);

  const loginSchema = useMemo(() => z.object({
    email: signInEmail(t('auth.invalidEmail')),
    code: z.string(),
  }), [t]);
  const loginForm = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: {
      email: "",
      code: "",
    },
  });
  const isSubmitting = loginForm.formState.isSubmitting;

  const { login, user, challenge, requestEmailVerification, loginWithPasskey } = useAuth();
  const sendFailureMessage = useAuthFailureMessage('toast.sendCodeFailed');
  const signInFailureMessage = useAuthFailureMessage('toast.loginErrorDesc');
  const [discoverableLoading, setDiscoverableLoading] = useState(false);
  const [resendLoading, setResendLoading] = useState(false);

  useEffect(() => {
    if (user) {
      setLocation(landingPath);
    }
  }, [user, setLocation, landingPath]);

  const handleDiscoverablePasskey = async () => {
    setDiscoverableLoading(true);
    try {
      const success = await loginWithPasskey();
      if (success) {
        setLocation(landingPath);
      }
    } finally {
      setDiscoverableLoading(false);
    }
  };

  useEffect(() => {
    if (focusedField !== null && !isSubmitting) loginForm.setFocus(focusedField);
  }, [focusedField, isSubmitting, loginForm]);

  const showStep = (step: LoginStep) => {
    setLoginStep(step);
    setFocusedField(step === 'verification' ? 'code' : 'email');
  };

  const sendFirstCode = async (email: string) => {
    try {
      await requestEmailVerification(email);
    } catch (error) {
      loginForm.setError('email', { message: sendFailureMessage(error) });
      return;
    }
    showStep('verification');
  };

  const verifyCode = async ({ email, code }: LoginFormValues) => {
    if (code === '') {
      loginForm.setError('code', { message: t('auth.codeRequired') });
      return;
    }

    try {
      const outcome = await login(email, code);
      loginForm.setValue('code', '');
      if (outcome === 'signed-in') setLocation(landingPath);
    } catch (error) {
      if (authFailureOf(apiErrorCode(error)) !== 'code-invalid') {
        loginForm.setError('code', { message: signInFailureMessage(error) });
        return;
      }
      loginForm.setValue('code', '');
      loginForm.setError('code', { message: t('auth.invalidCode') });
    }
  };

  const onLoginSubmit = async (values: LoginFormValues) =>
    (loginStep === 'email' ? sendFirstCode(values.email) : verifyCode(values));

  const handleResendCode = async () => {
    setResendLoading(true);
    try {
      await requestEmailVerification(loginForm.getValues().email);
      loginForm.clearErrors('code');
      loginForm.setValue('code', '');
    } catch (error) {
      loginForm.setError('code', { message: sendFailureMessage(error) });
    } finally {
      setResendLoading(false);
    }
  };

  const passkeyOption = passkeysAvailable && (
    <>
      <div className="relative">
        <div className="absolute inset-0 flex items-center">
          <span className="w-full border-t" />
        </div>
        <div className="relative flex justify-center text-xs uppercase">
          <span className="bg-card px-2 text-muted-foreground">{t('auth.or')}</span>
        </div>
      </div>

      <Button
        type="button"
        variant="secondary"
        className="w-full"
        onClick={() => { void handleDiscoverablePasskey(); }}
        disabled={isSubmitting || discoverableLoading}
      >
        {discoverableLoading ? (
          <>
            <Loader2 className="mr-2 h-4 w-4 animate-spin" />
            {t('auth.authenticating')}
          </>
        ) : (
          t('auth.signInPasskey')
        )}
      </Button>
    </>
  );

  const loginFormContent = (
    <Form {...loginForm}>
      <form onSubmit={(event) => { void loginForm.handleSubmit(onLoginSubmit)(event); }} className="space-y-4">
        {loginStep === 'email' ? (
          <>
            <FormField
              control={loginForm.control}
              name="email"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>{t('auth.email')}</FormLabel>
                  <FormControl>
                    <Input
                      {...field}
                      type="email"
                      autoComplete="username"
                      placeholder={t('auth.emailPlaceholder')}
                      disabled={isSubmitting}
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <Button type="submit" className="w-full" disabled={isSubmitting || discoverableLoading}>
              {isSubmitting ? (
                <>
                  <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                  {t('auth.sending')}
                </>
              ) : (
                t('auth.sendCode')
              )}
            </Button>

            {passkeyOption}
          </>
        ) : (
          <>
            <div className="flex items-center justify-between gap-2 text-sm">
              <span className="min-w-0 truncate">{loginForm.getValues().email}</span>
              <Button
                variant="link"
                size="sm"
                type="button"
                onClick={() => {
                  loginForm.resetField('code');
                  showStep('email');
                }}
                className="h-auto p-0"
                disabled={isSubmitting || discoverableLoading}
              >
                {t('auth.change')}
              </Button>
            </div>

            <FormField
              control={loginForm.control}
              name="code"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>{t('auth.verificationCode')}</FormLabel>
                  <FormControl>
                    <EmailCodeInput
                      {...field}
                      codeLength={null}
                      placeholder={t('auth.verificationCodePlaceholder')}
                      disabled={isSubmitting}
                    />
                  </FormControl>
                  <FormDescription>
                    {t(codeDeliveryHintKey(emailDelivery))}
                  </FormDescription>
                  <FormMessage />
                </FormItem>
              )}
            />

            <Button type="submit" className="w-full" disabled={isSubmitting || resendLoading}>
              {isSubmitting ? (
                <>
                  <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                  {t('auth.verifying')}
                </>
              ) : (
                t('auth.verifyLogin')
              )}
            </Button>

            <Button
              type="button"
              variant="ghost"
              size="sm"
              className="w-full"
              onClick={() => { void handleResendCode(); }}
              disabled={isSubmitting || resendLoading}
            >
              {resendLoading ? (
                <>
                  <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                  {t('auth.sending')}
                </>
              ) : (
                t('auth.resendCode')
              )}
            </Button>

            {passkeyOption}
          </>
        )}
      </form>
    </Form>
  );

  const openPanel = () => setLocation(landingPath);
  const signInStep = challenge ? 2 : LOGIN_STEPS.indexOf(loginStep);
  const signInContent = challenge ? (
    <SecondFactorChallenge key={challenge.challenge} challenge={challenge} onSignedIn={openPanel} />
  ) : publicSettings?.signInMethod === 'password' ? (
    <PasswordLoginForm onSignedIn={openPanel} />
  ) : loginFormContent;

  return (
    <div className="min-h-screen flex items-center justify-center bg-background">
      <div className="max-w-md w-full p-4 md:p-10">
        <div className="flex flex-col justify-center">
          <h1 className="sr-only">{t('pageTitles.staffLogin')}</h1>
          <SignInBrand />

          <Card className="shadow-card">
            <CardContent className="pt-6 space-y-4">
              {setupPhase === 'unclaimed' ? (
                <Notice variant="warning" title={t('auth.notSetUpTitle')}>
                  {t('auth.notSetUpDesc')}
                </Notice>
              ) : (
                <div className="-mx-6 overflow-x-clip px-6">
                  <StepSlide step={signInStep}>{signInContent}</StepSlide>
                </div>
              )}
              {setupPhase === 'owner-sign-in' && (
                <Notice variant="info" title={t('auth.ownerSignInTitle')}>
                  {t('auth.ownerSignInDesc')}
                </Notice>
              )}
              {(setupPhase === 'unclaimed' || setupPhase === 'owner-sign-in') && (
                <Button asChild variant={setupPhase === 'unclaimed' ? 'default' : 'secondary'} className="w-full">
                  <Link href={setupPath()}>
                    {t('auth.openSetup')}
                  </Link>
                </Button>
              )}
            </CardContent>
          </Card>

          {setupPhase !== 'unclaimed' && (
            <p className="mt-6 text-center text-xs text-muted-foreground">{t('auth.inGameLoginHint')}</p>
          )}
        </div>
      </div>
    </div>
  );
};

export default AuthPage;
