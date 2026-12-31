import { useTranslation } from 'react-i18next';
import { Label } from '@/components/ui/Label';
import { RadioGroup, RadioGroupItem } from '@/components/ui/RadioGroup';
import type { SignInMethodId } from '@/features/auth/sign-in';
import { SIGN_IN_METHODS, SIGN_IN_METHOD_LABEL_KEYS, signInMethodOf } from '@/features/settings/staff/sign-in/sign-in-policy';

const METHOD_DESCRIPTION_KEYS: Record<SignInMethodId, string> = {
  'email-code': 'pages.setup.account.emailCodeDescription',
  password: 'pages.setup.account.passwordDescription',
};

interface SignInMethodFieldProps {
  value: SignInMethodId;
  onChange: (method: SignInMethodId) => void;
  disabled?: boolean;
}

export function SignInMethodField({ value, onChange, disabled = false }: SignInMethodFieldProps) {
  const { t } = useTranslation();

  const select = (selected: string) => {
    const method = signInMethodOf(selected);
    if (method !== undefined) onChange(method);
  };

  return (
    <RadioGroup value={value} onValueChange={select} disabled={disabled} aria-label={t('settings.signIn.title')}>
      {SIGN_IN_METHODS.map((method) => {
        const itemId = `sign-in-method-${method}`;
        const descriptionId = `${itemId}-description`;
        return (
          <div key={method} className="flex items-start gap-2">
            <RadioGroupItem id={itemId} value={method} className="mt-0.5" aria-describedby={descriptionId} />
            <div className="space-y-1">
              <Label htmlFor={itemId}>{t(SIGN_IN_METHOD_LABEL_KEYS[method])}</Label>
              <p id={descriptionId} className="text-sm text-muted-foreground">{t(METHOD_DESCRIPTION_KEYS[method])}</p>
            </div>
          </div>
        );
      })}
    </RadioGroup>
  );
}
