import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSignInMethod } from '@/app/use-public-settings';
import { Button } from '@/components/ui/Button';
import { toast } from '@/components/ui/use-toast';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { SettingRow } from '../../layout/SettingFields';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { PasswordResetLinkDialog } from './PasswordResetLinkDialog';
import { useStaffSecurity, type PasswordResetLink, type useCreatePasswordResetLink, type useResetSecondFactor } from './staff-security';

interface MemberSecurityProps {
  staffId: string;
  createLink: ReturnType<typeof useCreatePasswordResetLink>;
  resetFactor: ReturnType<typeof useResetSecondFactor>;
}

export function MemberSecurity({ staffId, createLink, resetFactor }: MemberSecurityProps) {
  const { t } = useTranslation();
  const failureMessage = useAuthFailureMessage();
  const signInMethod = useSignInMethod();
  const security = useStaffSecurity();
  const confirmation = useConfirmation();
  const [link, setLink] = useState<PasswordResetLink | null>(null);

  if (security.data === undefined) return <SettingsLoadPlaceholder loads={[security]} />;
  const member = security.data.find((entry) => entry.staffId === staffId);
  if (member === undefined || member.owner) return null;

  const showFailure = (error: unknown) => {
    toast({ title: t('toast.error'), description: failureMessage(error), variant: 'destructive' });
  };

  const reset = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.staff.security.resetFactor'),
      description: t('settings.staff.security.resetFactorDesc'),
      action: t('common.reset'),
      destructive: true,
    });
    if (confirmed) resetFactor.mutate(staffId, { onError: showFailure });
  };

  return (
    <div>
      {signInMethod === 'password' && (
        <SettingRow label={t('settings.staff.security.password')} hint={member.hasPassword ? undefined : t('settings.staff.security.noPassword')}>
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={createLink.isPending}
            onClick={() => { createLink.mutate(staffId, { onSuccess: setLink, onError: showFailure }); }}
          >
            {t('settings.staff.security.createResetLink')}
          </Button>
        </SettingRow>
      )}
      <SettingRow label={t('settings.staff.security.twoFactor')} hint={member.hasSecondFactor ? undefined : t('settings.staff.security.noTwoFactor')}>
        {member.hasSecondFactor && (
          <Button type="button" size="sm" variant="secondary" disabled={resetFactor.isPending} onClick={() => { void reset(); }}>
            {t('common.reset')}
          </Button>
        )}
      </SettingRow>
      <PasswordResetLinkDialog link={link} onClose={() => { setLink(null); }} />
      {confirmation.dialog}
    </div>
  );
}
