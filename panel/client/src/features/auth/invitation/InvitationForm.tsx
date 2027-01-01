import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import { NewPasswordFields } from '@/features/auth/password/NewPasswordFields';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import type { useAcceptInvitation } from '@/features/settings/staff/members/staff';
import { toSignInChallenge, type SignInMethodId } from '@/features/auth/sign-in';
import { useAuth } from '@/app/session/use-auth';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useNewPassword } from '@/features/auth/password/use-new-password';
import { profileRejectionKey } from '@/features/auth/auth-errors';
import { optionalField } from '@/lib/defined-fields';
import { DISPLAY_NAME_MAX_LENGTH, isValidDisplayName, storedDisplayName } from '@/features/auth/display-name';
import { apiErrorCode } from '@/api/http-error';
import { PANEL_HOME_PATH, PANEL_SIGN_IN_PATH } from '@/lib/navigation/return-path';
import { invitationFormRefusalOf } from './invitation-refusal';

interface InvitationFormProps {
  readonly token: string;
  readonly email: string;
  readonly method: SignInMethodId;
  readonly acceptance: ReturnType<typeof useAcceptInvitation>;
  readonly onSignInRulesChanged: () => void;
}

export function InvitationForm({ token, email, method, acceptance, onSignInRulesChanged }: InvitationFormProps) {
  const { t } = useTranslation();
  const id = useId();
  const [, navigate] = useLocation();
  const { receiveSignInResponse } = useAuth();
  const failureMessage = useAuthFailureMessage('pages.acceptInvitation.error');
  const newPassword = useNewPassword();
  const [displayName, setDisplayName] = useState('');
  const choosesPassword = method === 'password';

  const failureCode = apiErrorCode(acceptance.error);
  const nameRefused = displayName.trim() !== '' && !isValidDisplayName(displayName);
  const serverRejectionKey = profileRejectionKey(failureCode);
  const nameRejectionKey = nameRefused ? 'settings.profileRejected.displayNameInvalid' : serverRejectionKey;
  const refusal = invitationFormRefusalOf(failureCode) === 'password-missing'
    ? t('auth.passwordNeeded')
    : failureMessage(acceptance.error);

  const join = () => {
    acceptance.mutate({
      token,
      username: storedDisplayName(displayName),
      ...optionalField('password', choosesPassword ? newPassword.password : undefined),
    }, {
      onSuccess: (response) => {
        if (toSignInChallenge(response) === null) {
          window.location.href = PANEL_HOME_PATH;
          return;
        }
        const openSignIn = () => { navigate(PANEL_SIGN_IN_PATH); };
        void receiveSignInResponse(response).then(openSignIn, openSignIn);
      },
      onError: (error) => {
        const kind = invitationFormRefusalOf(apiErrorCode(error));
        if (kind === 'password-missing' || kind === 'credentials') onSignInRulesChanged();
      },
    });
  };

  return (
    <form
      className="space-y-4 text-left"
      onSubmit={(event) => {
        event.preventDefault();
        join();
      }}
    >
      <p className="break-all">{t('pages.acceptInvitation.invited', { email })}</p>
      <div className="space-y-2">
        <Label htmlFor={`${id}-name`}>{t('settings.panelDisplayName')}</Label>
        <Input
          id={`${id}-name`}
          value={displayName}
          onChange={(event) => { setDisplayName(event.target.value); }}
          maxLength={DISPLAY_NAME_MAX_LENGTH}
          autoComplete="nickname"
          required
          aria-invalid={nameRejectionKey !== null}
          aria-describedby={nameRejectionKey === null ? undefined : `${id}-name-problem`}
        />
        {nameRejectionKey !== null && (
          <p id={`${id}-name-problem`} role="alert" className="text-xs text-destructive-text">{t(nameRejectionKey)}</p>
        )}
      </div>
      {choosesPassword && <NewPasswordFields control={newPassword.fields} account={email} />}
      {acceptance.isError && serverRejectionKey === null && <Notice variant="error" announce>{refusal}</Notice>}
      <Button
        type="submit"
        className="w-full"
        disabled={acceptance.isPending || !isValidDisplayName(displayName) || (choosesPassword && !newPassword.ready)}
      >
        {t('pages.acceptInvitation.submit')}
      </Button>
    </form>
  );
}
