import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'wouter';
import type { TFunction } from 'i18next';
import { InvitationForm } from '@/features/auth/invitation/InvitationForm';
import { invitationFormRefusalOf } from '@/features/auth/invitation/invitation-refusal';
import PageContainer from '@/components/ui/PageContainer';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { classifyAcceptInvitationFailure, useAcceptInvitation, type AcceptInvitationFailure } from '@/features/settings/staff/members/staff';
import { useInvitationInspection } from '@/features/auth/sign-in';
import { useAuth } from '@/app/session/use-auth';
import { useCapturedLinkToken } from '@/lib/navigation/use-search-param';
import { toast } from '@/components/ui/use-toast';
import { apiErrorCode } from '@/api/http-error';
import { PANEL_HOME_PATH } from '@/lib/navigation/return-path';
import { INVITATION_LINK } from '@/lib/navigation/token-link';

function failureText(failure: AcceptInvitationFailure, t: TFunction): string {
  switch (failure) {
    case 'already-staff':
      return t('pages.acceptInvitation.alreadyStaff');
    case 'invalid-link':
      return t('pages.acceptInvitation.invalidLink');
    case 'unknown':
      return t('pages.acceptInvitation.error');
  }
}

function acceptanceFailure(error: Error | null): AcceptInvitationFailure | null {
  if (error === null || invitationFormRefusalOf(apiErrorCode(error)) !== null) return null;
  return classifyAcceptInvitationFailure(error);
}

function Invitation({ token }: { token: string }) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const { user, isLoading } = useAuth();
  const acceptance = useAcceptInvitation();
  const inspection = useInvitationInspection(token, !isLoading && !user && !acceptance.isSuccess);
  const isJoining = acceptance.isPending || acceptance.isSuccess;

  useEffect(() => {
    if (!user || isJoining) return;
    toast({
      title: t('pages.acceptInvitation.alreadyLoggedInTitle'),
      description: t('pages.acceptInvitation.alreadyLoggedInDesc'),
      variant: 'destructive',
    });
    navigate(PANEL_HOME_PATH);
  }, [user, isJoining, navigate, t]);

  if (acceptance.isSuccess) return <p>{t('pages.acceptInvitation.accepted')}</p>;

  const refused = acceptanceFailure(acceptance.error);
  if (refused === 'already-staff' || refused === 'invalid-link') return <p>{failureText(refused, t)}</p>;

  if (inspection.isLoadingError) {
    const failure = classifyAcceptInvitationFailure(inspection.error);
    return failure === 'unknown'
      ? <LoadFailure message={failureText(failure, t)} onRetry={() => { void inspection.refetch(); }} />
      : <p>{failureText(failure, t)}</p>;
  }

  if (!inspection.data) return <p>{t('pages.acceptInvitation.verifying')}</p>;

  return (
    <InvitationForm
      token={token}
      email={inspection.data.email}
      method={inspection.data.method}
      acceptance={acceptance}
      onSignInRulesChanged={() => { void inspection.refetch(); }}
    />
  );
}

const AcceptInvitationPage = () => {
  const { t } = useTranslation();
  const token = useCapturedLinkToken(INVITATION_LINK);

  return (
    <PageContainer>
      <div className="flex items-center justify-center h-screen">
        <div className="w-full max-w-sm text-center">
          <h1 className="text-2xl font-bold mb-4">{t('pages.acceptInvitation.title')}</h1>
          {token === '' ? <p>{t('pages.acceptInvitation.invalidLink')}</p> : <Invitation key={token} token={token} />}
        </div>
      </div>
    </PageContainer>
  );
};

export default AcceptInvitationPage;
