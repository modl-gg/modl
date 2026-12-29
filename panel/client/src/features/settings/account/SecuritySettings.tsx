import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2, LogOut } from 'lucide-react';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { StatusBadge } from '@/components/ui/StatusBadge';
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
import { toast } from '@/components/ui/use-toast';
import { useAuth } from '@/app/session/use-auth';
import { usePanelSessions, useRevokePanelSession, type PanelSession } from '@/features/auth/account';
import { useAccountSecurity } from '@/features/auth/sign-in';
import { detectBrowser, detectOperatingSystem } from '@/features/settings/account/user-agent-labels';
import PasskeySettings from './PasskeySettings';
import { AuthenticatorCard } from './AuthenticatorCard';
import { PasswordCard } from './PasswordCard';
import { SettingsLoadPlaceholder, SettingsSections } from '../layout/SettingsSections';
import { formatDateOnly } from '@/lib/time/date-utils';

function AccountSecuritySections() {
  const securityLoad = useAccountSecurity();
  const security = securityLoad.data;

  if (security === undefined) return <SettingsLoadPlaceholder loads={[securityLoad]} />;

  return (
    <>
      <PasswordCard security={security} />
      <AuthenticatorCard security={security} />
      <PasskeySettings security={security} />
    </>
  );
}

function SessionsSection() {
  const { t } = useTranslation();
  const { logout, signOutAllSessions } = useAuth();
  const sessions = usePanelSessions();
  const revokeSession = useRevokePanelSession();
  const [pendingSession, setPendingSession] = useState<PanelSession | null>(null);
  const [signAllOutOpen, setSignAllOutOpen] = useState(false);
  const removingId = revokeSession.isPending ? revokeSession.variables : null;

  const confirmRemoveSession = () => {
    const session = pendingSession;
    setPendingSession(null);
    if (!session) return;

    if (session.isCurrent) {
      logout();
      return;
    }

    revokeSession.mutate(session.id, {
      onError: () => {
        toast({ title: t('settings.sessions.removeFailed'), variant: 'destructive' });
      },
    });
  };

  return (
    <section className="space-y-3">
      <h3 className="text-label font-semibold">{t('settings.sessions.title')}</h3>

      {sessions.isLoadingError ? (
        <LoadFailure
          message={t('settings.sessions.loadFailed')}
          retrying={sessions.isFetching}
          onRetry={() => { void sessions.refetch(); }}
        />
      ) : sessions.data === undefined ? (
        <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
      ) : sessions.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">{t('settings.sessions.empty')}</p>
      ) : (
        <div className="space-y-2">
          {sessions.data.map((s) => {
            const ua = s.userAgent ?? '';
            const browser = detectBrowser(ua) ?? t('settings.sessions.unknownBrowser');
            const os = detectOperatingSystem(ua) ?? t('settings.sessions.unknownOs');
            const added = s.createdAt ? formatDateOnly(s.createdAt) : '-';
            return (
              <div key={s.id} className="flex items-center gap-3 rounded-md border px-3 py-2">
                <div className="flex-1 min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <p className="text-sm font-medium">{t('settings.sessions.deviceSummary', { browser, os })}</p>
                    {s.isCurrent && <StatusBadge intent="info">{t('settings.sessions.current')}</StatusBadge>}
                  </div>
                  <p className="text-xs text-muted-foreground truncate">
                    {t('settings.sessions.sessionDetails', { ip: s.ipAddress ?? t('settings.sessions.unknownIp'), added })}
                  </p>
                </div>
                <IconAction
                  icon={removingId === s.id ? Loader2 : LogOut}
                  iconClassName={removingId === s.id ? 'animate-spin' : undefined}
                  label={t('settings.sessions.signOutSession')}
                  destructive
                  className="shrink-0"
                  disabled={removingId === s.id}
                  onClick={() => { setPendingSession(s); }}
                />
              </div>
            );
          })}
        </div>
      )}

      <Button
        variant="secondary"
        size="sm"
        onClick={() => setSignAllOutOpen(true)}
      >
        {t('settings.sessions.signAllOut')}
      </Button>

      <AlertDialog open={pendingSession !== null} onOpenChange={(open) => { if (!open) setPendingSession(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('settings.sessions.removeTitle')}</AlertDialogTitle>
            <AlertDialogDescription>
              {pendingSession?.isCurrent
                ? t('settings.sessions.removeCurrentDescription')
                : t('settings.sessions.removeDescription')}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('common.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={confirmRemoveSession}>{t('settings.sessions.removeAction')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <AlertDialog open={signAllOutOpen} onOpenChange={setSignAllOutOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t('settings.sessions.signAllOutTitle')}</AlertDialogTitle>
            <AlertDialogDescription>{t('settings.sessions.signAllOutDescription')}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t('common.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => signOutAllSessions()}>{t('settings.sessions.signAllOut')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </section>
  );
}

export default function SecuritySettings() {
  return (
    <SettingsSections>
      <AccountSecuritySections />
      <SessionsSection />
    </SettingsSections>
  );
}
