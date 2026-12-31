import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Field, FieldGroup } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { CredentialProofDialog } from '@/features/auth/second-factor/CredentialProofDialog';
import { useAccountSecurity } from '@/features/auth/sign-in';
import { useConfirmEmailChange, useSendEmailChangeCode } from '@/features/auth/account';
import { useAuth } from '@/app/session/use-auth';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { useEmailDelivery } from '@/app/use-public-settings';
import { toast } from '@/components/ui/use-toast';
import { codeDeliveryHintKey } from '@/features/auth/code-delivery';
import type { ProofFactors } from '@/features/auth/second-factor/reauthentication';
import { navigationAllowed } from '@/lib/navigation/guarded-location';
import { isValidDisplayName } from '@/features/auth/display-name';
import { describeError } from '@/api/http-error';
import { PANEL_SIGN_IN_PATH } from '@/lib/navigation/return-path';
import { SUPPORTED_LANGUAGES } from '@/lib/languages';
import { PRETTY_DATE_FORMAT, formatPrettyDateTime } from '@/lib/time/date-utils';
import MinecraftAccountSettings from './MinecraftAccountSettings';
import { SettingsPageAction } from '../layout/SettingsPageFrame';
import { SettingsSection } from '../layout/SettingsSections';
import { useProfilePreferencesDraft } from './use-account-profile-state';

const DATE_FORMAT_PATTERNS = ['MM/DD/YYYY', 'DD/MM/YYYY', 'YYYY-MM-DD'] as const;

const DATE_FORMAT_SAMPLE = new Date(2026, 0, 15, 12, 0);

const EMAIL_CHANGE_RELOAD_DELAY_MS = 1000;

function EmailField() {
  const { t } = useTranslation();
  const { user } = useAuth();
  const [emailOverride, setEmailOverride] = useState<string | null>(null);
  const [codeSent, setCodeSent] = useState(false);
  const [code, setCode] = useState('');
  const [awaitingReload, setAwaitingReload] = useState(false);
  const emailDelivery = useEmailDelivery();
  const sendCode = useSendEmailChangeCode();
  const confirmChange = useConfirmEmailChange();
  const { data: security } = useAccountSecurity();
  const email = emailOverride ?? user?.email ?? '';
  const changed = email.trim() !== '' && email.trim() !== user?.email;
  const confirming = confirmChange.isPending || awaitingReload;
  const canConfirm = security !== undefined && !confirming && code !== '';

  const showError = (error: unknown) => {
    toast({ title: t('toast.error'), description: describeError(error, t('settings.emailUpdateFailed')), variant: 'destructive' });
  };
  const { run, request: proofRequest } = useCredentialProof(showError);

  const cancel = () => {
    setCodeSent(false);
    setCode('');
  };

  const requestCode = () => {
    sendCode.mutate(email.trim(), {
      onSuccess: () => {
        setCodeSent(true);
      },
      onError: showError,
    });
  };

  const confirm = (factors: ProofFactors) => {
    void run(factors.emailChangeProof, async (proof) => {
      await confirmChange.mutateAsync({ newEmail: email.trim(), code, proof });
      toast({ title: t('settings.emailUpdated') });
      cancel();
      setAwaitingReload(true);
      setTimeout(() => { window.location.reload(); }, EMAIL_CHANGE_RELOAD_DELAY_MS);
    });
  };

  return (
    <>
      <Field layout="wide" label={t('settings.email')}>
        {(control) => (
          <div className="flex items-center gap-2">
            <Input
              {...control}
              type="email"
              value={email}
              onChange={(event) => {
                setEmailOverride(event.target.value);
                cancel();
              }}
              disabled={codeSent}
            />
            {changed && !codeSent && (
              <Button variant="secondary" onClick={requestCode} disabled={sendCode.isPending}>{t('common.update')}</Button>
            )}
          </div>
        )}
      </Field>
      {codeSent && (
        <Field
          layout="wide"
          label={t('settings.emailCodePlaceholder')}
          hint={(
            <>
              {t(codeDeliveryHintKey(emailDelivery))}
              <span className="mt-1 block text-warning">{t('settings.emailChangeWarning')}</span>
            </>
          )}
        >
          {(control) => (
            <div className="flex items-center gap-2">
              <Input
                {...control}
                autoComplete="one-time-code"
                value={code}
                onChange={(event) => { setCode(event.target.value); }}
                onKeyDown={(event) => { if (event.key === 'Enter' && canConfirm) confirm(security); }}
              />
              <Button variant="secondary" onClick={() => { if (security) confirm(security); }} disabled={!canConfirm}>
                {t('settings.verifyEmailCode')}
              </Button>
              <Button variant="ghost" disabled={confirming} onClick={cancel}>{t('common.cancel')}</Button>
            </div>
          )}
        </Field>
      )}
      <CredentialProofDialog request={proofRequest} />
    </>
  );
}

function PreferenceFields() {
  const { t } = useTranslation();
  const preferences = useProfilePreferencesDraft();
  const { username, language, dateFormat } = preferences.value;

  return (
    <>
      <Field layout="wide" label={t('settings.panelDisplayName')}>
        {(control) => (
          <Input
            {...control}
            value={username}
            onChange={(event) => { preferences.update((current) => ({ ...current, username: event.target.value })); }}
            placeholder={t('settings.displayNamePlaceholder')}
            aria-invalid={!isValidDisplayName(username)}
          />
        )}
      </Field>
      <EmailField />
      <Field layout="wide" label={t('settings.language')}>
        {(control) => (
          <Select value={language} onValueChange={(next) => { preferences.update((current) => ({ ...current, language: next })); }}>
            <SelectTrigger {...control}><SelectValue /></SelectTrigger>
            <SelectContent>
              {SUPPORTED_LANGUAGES.map((supported) => (
                <SelectItem key={supported.code} value={supported.code}>{supported.nativeName}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
      </Field>
      <Field layout="wide" label={t('settings.dateFormat')}>
        {(control) => (
          <Select value={dateFormat} onValueChange={(next) => { preferences.update((current) => ({ ...current, dateFormat: next })); }}>
            <SelectTrigger {...control}><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value={PRETTY_DATE_FORMAT}>{formatPrettyDateTime(DATE_FORMAT_SAMPLE)}</SelectItem>
              {DATE_FORMAT_PATTERNS.map((pattern) => (
                <SelectItem key={pattern} value={pattern}>{`${pattern} HH:mm`}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}
      </Field>
    </>
  );
}

export default function ProfileSettings() {
  const { t } = useTranslation();
  const { logout } = useAuth();

  return (
    <SettingsSection>
      <SettingsPageAction>
        <Button variant="secondary" className="h-9" onClick={() => { if (navigationAllowed(PANEL_SIGN_IN_PATH)) logout(); }}>{t('common.signOut')}</Button>
      </SettingsPageAction>
      <PreferenceFields />
      <FieldGroup label={t('settings.minecraftAccount.title')}>
        <MinecraftAccountSettings />
      </FieldGroup>
    </SettingsSection>
  );
}
