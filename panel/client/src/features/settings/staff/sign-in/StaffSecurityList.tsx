import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/AlertDialog';
import { useSignInMethod } from '@/app/use-public-settings';
import {
  useCreatePasswordResetLink,
  useResetSecondFactor,
  useStaffSecurity,
  type PasswordResetLink,
  type StaffSecurityMember,
} from '@/features/settings/staff/sign-in/staff-security';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { toast } from '@/components/ui/use-toast';
import { describeError } from '@/api/http-error';
import { PasswordResetLinkDialog } from './PasswordResetLinkDialog';

function MemberActions({ staffId, member }: { staffId: string; member: StaffSecurityMember }) {
  const { t } = useTranslation();
  const failureMessage = useAuthFailureMessage();
  const signInMethod = useSignInMethod();
  const createLink = useCreatePasswordResetLink();
  const resetFactor = useResetSecondFactor();
  const [link, setLink] = useState<PasswordResetLink | null>(null);
  const [confirmingReset, setConfirmingReset] = useState(false);

  const showFailure = (error: unknown) => {
    toast({ title: t('toast.error'), description: failureMessage(error), variant: 'destructive' });
  };

  return (
    <div className="flex flex-wrap gap-2">
      {signInMethod === 'password' && (
        <Button
          type="button"
          size="sm"
          variant="secondary"
          disabled={createLink.isPending}
          onClick={() => createLink.mutate(staffId, { onSuccess: setLink, onError: showFailure })}
        >
          {t('settings.staff.security.createResetLink')}
        </Button>
      )}
      {member.hasSecondFactor && (
        <Button type="button" size="sm" variant="secondary" disabled={resetFactor.isPending} onClick={() => setConfirmingReset(true)}>
          {t('settings.staff.security.resetFactor')}
        </Button>
      )}
      <PasswordResetLinkDialog link={link} onClose={() => setLink(null)} />
      <AlertDialog open={confirmingReset} onOpenChange={setConfirmingReset}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('settings.staff.security.resetFactor')}</AlertDialogTitle>
            <AlertDialogDescription>{t('settings.staff.security.resetFactorDesc')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('common.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => resetFactor.mutate(staffId, { onError: showFailure })}>
              {t('settings.staff.security.resetFactor')}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}

function SecurityMemberList() {
  const { t } = useTranslation();
  const members = useStaffSecurity();

  if (members.isLoadingError) {
    return (
      <LoadFailure
        message={describeError(members.error, t('common.unknownError'))}
        retrying={members.isFetching}
        onRetry={() => { void members.refetch(); }}
      />
    );
  }
  if (members.data === undefined) return <LoadingSpinner className="h-5 w-5 text-muted-foreground" />;

  return (
    <ul className="divide-y rounded-md border">
      {members.data.map((member) => (
        <li key={member.email} className="flex flex-wrap items-center justify-between gap-2 p-3">
          <div className="min-w-0 space-y-1">
            <p className="break-all text-sm">{member.email}</p>
            <div className="flex flex-wrap gap-1">
              <Badge variant="outline">
                {t(member.hasPassword ? 'settings.staff.security.password' : 'settings.staff.security.noPassword')}
              </Badge>
              {member.hasSecondFactor && <Badge variant="outline">{t('settings.staff.security.twoFactor')}</Badge>}
            </div>
          </div>
          {!member.owner && member.staffId !== null && <MemberActions staffId={member.staffId} member={member} />}
        </li>
      ))}
    </ul>
  );
}

export function StaffSecurityList() {
  const { t } = useTranslation();

  return (
    <section className="space-y-3">
      <h3 className="text-label font-semibold">{t('settings.staff.security.title')}</h3>
      <SecurityMemberList />
    </section>
  );
}
