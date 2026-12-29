import { useTranslation } from 'react-i18next';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import { Switch } from '@/components/ui/Switch';
import { useAccountSecurity, useSignInSettings, useUpdateSignInSettings, type SignInMethodId, type SignInSettings } from '@/features/auth/sign-in';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useEmailDelivery } from '@/app/use-public-settings';
import { ownerPasswordMissingFor } from '@/features/settings/staff/sign-in/sign-in-policy';
import { SignInMethodField } from './SignInMethodField';
import { StaffSecurityList } from './StaffSecurityList';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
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

  return (
    <SettingsSections>
      <SettingsSection title={t('settings.signIn.title')}>
        <SignInMethodField
          value={draft.value.method}
          onChange={(method) => { draft.update((current) => ({ ...current, method })); }}
        />
        {ownerPasswordMissingFor(draft.value.method, ownerHasPassword) && (
          <p className="text-sm text-destructive-text">{t('settings.signIn.ownerPasswordRequired')}</p>
        )}
        {!emailDelivery && <p className="text-xs text-muted-foreground">{t('settings.signIn.switchEmailDesc')}</p>}
      </SettingsSection>
      <SettingsSection>
        <div className="flex items-start justify-between gap-4">
          <div className="space-y-1">
            <Label htmlFor="require-second-factor">{t('settings.signIn.requireTitle')}</Label>
            <p className="text-xs text-muted-foreground">{t('settings.signIn.requireDesc', { number: settings.withoutSecondFactorCount })}</p>
          </div>
          <Switch
            id="require-second-factor"
            checked={draft.value.secondFactorRequired}
            onCheckedChange={(secondFactorRequired) => { draft.update((current) => ({ ...current, secondFactorRequired })); }}
          />
        </div>
        <Notice variant="warning">{t('settings.signIn.noRecovery')}</Notice>
      </SettingsSection>
      <StaffSecurityList />
      {confirmation.dialog}
    </SettingsSections>
  );
}
