import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/Field';
import { Notice } from '@/components/ui/Notice';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { useAccountSecurity, useSignInSettings, useUpdateSignInSettings, type SignInMethodId, type SignInSettings } from '@/features/auth/sign-in';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useEmailDelivery } from '@/app/use-public-settings';
import { ownerPasswordMissingFor, SIGN_IN_METHODS, SIGN_IN_METHOD_LABEL_KEYS, signInMethodOf } from '@/features/settings/staff/sign-in/sign-in-policy';
import { SwitchRow } from '../../layout/SettingFields';
import { SettingsLoadPlaceholder, SettingsSection } from '../../layout/SettingsSections';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useSettingsDraft } from '../../save/use-settings-draft';

interface SignInPolicy {
  method: SignInMethodId;
  secondFactorRequired: boolean;
}

const EMAIL_CODE_POLICY: SignInPolicy = { method: 'email-code', secondFactorRequired: false };

function policyOf(settings: SignInSettings): SignInPolicy {
  return { method: settings.method, secondFactorRequired: settings.secondFactorRequired };
}

export function SignInSettingsCard() {
  const { t } = useTranslation();
  const failureMessage = useAuthFailureMessage();
  const settingsQuery = useSignInSettings();
  const settings = settingsQuery.data;
  const securityQuery = useAccountSecurity();
  const ownerHasPassword = securityQuery.data?.hasPassword === true;
  const update = useUpdateSignInSettings();
  const confirmation = useConfirmation();
  const emailDelivery = useEmailDelivery();

  const draft = useSettingsDraft({
    snapshot: settings,
    fallback: EMAIL_CODE_POLICY,
    valueOf: policyOf,
    isValid: (policy) => !ownerPasswordMissingFor(policy.method, ownerHasPassword),
    describeRejection: failureMessage,
    save: async (policy, base) => {
      if (policy.method === 'password' && base.method !== 'password') {
        const confirmed = await confirmation.confirm({
          title: t('settings.signIn.switchPasswordTitle'),
          description: t('settings.signIn.switchPasswordDesc', { number: base.withoutPasswordCount }),
          action: t('settings.saveBar.save'),
        });
        if (!confirmed) return null;
      }
      return update.mutateAsync({ expectedVersion: base.version, ...policy });
    },
  });

  if (settings === undefined || securityQuery.data === undefined) return <SettingsLoadPlaceholder loads={[settingsQuery, securityQuery]} />;

  const selectMethod = (selected: string) => {
    const method = signInMethodOf(selected);
    if (method !== undefined) draft.update((current) => ({ ...current, method }));
  };

  return (
    <SettingsSection>
      <Field
        layout="wide"
        label={t('settings.signIn.title')}
        hint={emailDelivery ? undefined : t('settings.signIn.switchEmailDesc')}
        error={ownerPasswordMissingFor(draft.value.method, ownerHasPassword) ? t('settings.signIn.ownerPasswordRequired') : undefined}
      >
        {(control) => (
          <Select value={draft.value.method} onValueChange={selectMethod}>
            <SelectTrigger {...control}><SelectValue /></SelectTrigger>
            <SelectContent>
              {SIGN_IN_METHODS.map((method) => <SelectItem key={method} value={method}>{t(SIGN_IN_METHOD_LABEL_KEYS[method])}</SelectItem>)}
            </SelectContent>
          </Select>
        )}
      </Field>
      <SwitchRow
        id="require-second-factor"
        label={t('settings.signIn.requireTitle')}
        hint={t('settings.signIn.requireDesc', { number: settings.withoutSecondFactorCount })}
        checked={draft.value.secondFactorRequired}
        onChange={(secondFactorRequired) => { draft.update((current) => ({ ...current, secondFactorRequired })); }}
      />
      <Notice variant="warning">{t('settings.signIn.noRecovery')}</Notice>
      {confirmation.dialog}
    </SettingsSection>
  );
}
