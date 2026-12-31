import { useTranslation } from 'react-i18next';
import { Loader2, LogOut } from 'lucide-react';
import { useAuth } from '@/app/session/use-auth';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { usePanelSessions, useRevokePanelSession, type PanelSession } from '@/features/auth/account';
import { detectBrowser, detectOperatingSystem } from '@/features/settings/account/user-agent-labels';
import { formatDateOnly } from '@/lib/time/date-utils';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';

function SessionRow({ session, removing, onRemove }: { session: PanelSession; removing: boolean; onRemove: () => void }) {
  const { t } = useTranslation();
  const userAgent = session.userAgent ?? '';
  const browser = detectBrowser(userAgent) ?? t('settings.sessions.unknownBrowser');
  const os = detectOperatingSystem(userAgent) ?? t('settings.sessions.unknownOs');
  return (
    <ListRow
      title={(
        <span className="flex flex-wrap items-center gap-x-2">
          {t('settings.sessions.deviceSummary', { browser, os })}
          {session.isCurrent && <StatusBadge intent="info">{t('settings.sessions.current')}</StatusBadge>}
        </span>
      )}
      description={t('settings.sessions.sessionDetails', {
        ip: session.ipAddress ?? t('settings.sessions.unknownIp'),
        added: session.createdAt ? formatDateOnly(session.createdAt) : '-',
      })}
      actions={(
        <IconAction
          variant="secondary"
          icon={removing ? Loader2 : LogOut}
          iconClassName={removing ? 'animate-spin' : undefined}
          label={t('settings.sessions.signOutSession')}
          destructive
          disabled={removing}
          onClick={onRemove}
        />
      )}
    />
  );
}

export function SessionList() {
  const { t } = useTranslation();
  const { logout, signOutAllSessions } = useAuth();
  const sessions = usePanelSessions();
  const revokeSession = useRevokePanelSession();
  const confirmation = useConfirmation();
  const removingId = revokeSession.isPending ? revokeSession.variables : null;

  const remove = async ({ id, isCurrent }: PanelSession) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.sessions.removeTitle'),
      description: t(isCurrent ? 'settings.sessions.removeCurrentDescription' : 'settings.sessions.removeDescription'),
      action: t('settings.sessions.removeAction'),
    });
    if (!confirmed) return;
    if (isCurrent) {
      logout();
      return;
    }
    revokeSession.mutate(id, {
      onError: () => {
        toast({ title: t('settings.sessions.removeFailed'), variant: 'destructive' });
      },
    });
  };

  const removeAll = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.sessions.signAllOutTitle'),
      description: t('settings.sessions.signAllOutDescription'),
      action: t('settings.sessions.signAllOut'),
    });
    if (confirmed) signOutAllSessions();
  };

  const renderSessions = () => {
    if (sessions.data === undefined) return <div className="py-4"><SettingsLoadPlaceholder loads={[sessions]} failureMessage={t('settings.sessions.loadFailed')} /></div>;
    if (sessions.data.length === 0) return <p className="py-4 text-sm text-muted-foreground">{t('settings.sessions.empty')}</p>;
    return (
      <ListRows>
        {sessions.data.map((session) => (
          <SessionRow key={session.id} session={session} removing={removingId === session.id} onRemove={() => { void remove(session); }} />
        ))}
      </ListRows>
    );
  };

  return (
    <ListGroup
      title={t('settings.sessions.title')}
      count={sessions.data?.length}
      actions={<Button variant="secondary" size="sm" onClick={() => { void removeAll(); }}>{t('settings.sessions.signAllOut')}</Button>}
    >
      {renderSessions()}
      {confirmation.dialog}
    </ListGroup>
  );
}
