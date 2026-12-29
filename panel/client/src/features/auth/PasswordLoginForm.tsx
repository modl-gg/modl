import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from '@/lib/zod';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Form, FormControl, FormField, FormItem, FormLabel, FormMessage } from '@/components/ui/Form';
import { Input } from '@/components/ui/Input';
import { Notice } from '@/components/ui/Notice';
import { useAuth } from '@/app/session/use-auth';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { usePasskeySignIn } from '@/features/auth/second-factor/use-passkey-sign-in';
import { signInEmail } from '@/features/auth/form-schemas';
import { usePasskeysAvailable } from '@/app/use-public-settings';
import { InsecurePasswordNotice } from './password/InsecurePasswordNotice';

export function PasswordLoginForm({ onSignedIn }: { onSignedIn: () => void }) {
  const { t } = useTranslation();
  const { loginWithPassword } = useAuth();
  const failureMessage = useAuthFailureMessage();
  const passkey = usePasskeySignIn(onSignedIn);
  const passkeysAvailable = usePasskeysAvailable();
  const [failure, setFailure] = useState<string | null>(null);
  const schema = useMemo(() => z.object({
    email: signInEmail(t('auth.invalidEmail')),
    password: z.string().min(1, { error: t('auth.passwordNeeded') }),
  }), [t]);

  type LoginValues = z.infer<typeof schema>;

  const form = useForm<LoginValues>({ resolver: zodResolver(schema), defaultValues: { email: '', password: '' } });

  const onSubmit = async ({ email, password }: LoginValues) => {
    setFailure(null);
    try {
      if (await loginWithPassword(email, password) === 'signed-in') onSignedIn();
    } catch (error) {
      setFailure(failureMessage(error));
      form.setValue('password', '');
    }
  };

  return (
    <Form {...form}>
      <form onSubmit={(event) => { void form.handleSubmit(onSubmit)(event); }} className="space-y-4" noValidate>
        <InsecurePasswordNotice />
        <FormField
          control={form.control}
          name="email"
          render={({ field }) => (
            <FormItem>
              <FormLabel>{t('auth.email')}</FormLabel>
              <FormControl>
                <Input {...field} type="email" autoComplete="username" placeholder={t('auth.emailPlaceholder')} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={form.control}
          name="password"
          render={({ field }) => (
            <FormItem>
              <FormLabel>{t('auth.password')}</FormLabel>
              <FormControl>
                <Input {...field} type="password" autoComplete="current-password" />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />
        {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
        <Button type="submit" className="w-full" disabled={form.formState.isSubmitting}>
          {form.formState.isSubmitting && <Loader2 className="mr-2 h-4 w-4 animate-spin" aria-hidden="true" />}
          {t('auth.signIn')}
        </Button>
        {passkeysAvailable && (
          <Button
            type="button"
            variant="secondary"
            className="w-full"
            disabled={passkey.pending}
            onClick={() => { void passkey.signIn(); }}
          >
            {t('auth.signInPasskey')}
          </Button>
        )}
        <p className="text-xs text-muted-foreground">{t('auth.forgotPassword')}</p>
      </form>
    </Form>
  );
}
