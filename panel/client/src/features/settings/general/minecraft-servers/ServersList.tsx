import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { KeyRound, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { Notice } from '@/components/ui/Notice';
import { TrashSolid } from '@/components/ui/solid-icons';
import { toast } from '@/components/ui/use-toast';
import { usePermissions } from '@/app/session/use-permissions';
import { useConnectedServers } from '@/features/settings/general/minecraft-servers/servers';
import {
  useCreateServerKey,
  useRevokeServerKey,
  useServerKeys,
  type IssuedServerKey,
  type ServerKey,
} from '@/features/settings/general/minecraft-servers/server-keys';
import { isRowConnected, needsServerKey, serverRows, type ServerRow } from '@/features/settings/general/minecraft-servers/server-rows';
import { SettingsLoadPlaceholder } from '../../layout/SettingsSections';
import { isSettingsLoadReady } from '../../layout/settings-load';
import { useConfirmedDeletion } from '../../layout/use-confirmed-deletion';
import { createKeyErrorKey, IssuedServerKeyDialog } from './IssuedServerKey';
import { connectionProblems, connectionSummary, serverRowName } from './server-details';
import { ServerDialog } from './ServerDialog';

function ServerStatus({ row }: { row: ServerRow }) {
  const { t } = useTranslation();
  const problems = [...new Set(row.connections.flatMap(connectionProblems))];
  if (problems.length > 0) return <span className="text-destructive-text">{problems.map((problem) => t(problem)).join(' · ')}</span>;
  return isRowConnected(row)
    ? <span className="text-success">{t('settings.servers.connected')}</span>
    : <span>{t('settings.servers.notConnected')}</span>;
}

interface ServerListRowProps {
  row: ServerRow;
  creatingKey: boolean;
  onOpen: () => void;
  onCreateKey: (name: string) => void;
  onRevoke: (serverKey: ServerKey) => void;
}

function ServerListRow({ row, creatingKey, onOpen, onCreateKey, onRevoke }: ServerListRowProps) {
  const { t } = useTranslation();
  const { serverKey, proxied, connections } = row;
  const summary = connections.length > 0
    ? connections.map((connection) => connectionSummary(connection, t)).join(' · ')
    : proxied?.address;

  if (needsServerKey(row)) {
    return (
      <ListRow
        title={serverRowName(row, t)}
        description={summary}
        actions={(
          <Button variant="secondary" size="sm" disabled={creatingKey} onClick={() => { onCreateKey(row.proxied.name); }}>
            <KeyRound aria-hidden="true" />
            {t('settings.servers.create')}
          </Button>
        )}
      />
    );
  }
  return (
    <ListRow
      title={serverRowName(row, t)}
      description={summary}
      onOpen={onOpen}
      column={<ServerStatus row={row} />}
      actions={serverKey !== null && (
        <IconAction variant="secondary" icon={TrashSolid} label={t('settings.servers.revoke')} destructive onClick={() => { onRevoke(serverKey); }} />
      )}
    />
  );
}

function Servers({ rows }: { rows: readonly ServerRow[] }) {
  const { t } = useTranslation();
  const createKey = useCreateServerKey();
  const { mutateAsync: revokeKey } = useRevokeServerKey();
  const [openedId, setOpenedId] = useState<string | null>(null);
  const [issued, setIssued] = useState<IssuedServerKey | null>(null);
  const [issuedOpen, setIssuedOpen] = useState(false);
  const opened = rows.find((row) => row.id === openedId);
  if (openedId !== null && opened === undefined) setOpenedId(null);
  const revocation = useConfirmedDeletion<ServerKey>({
    request: ({ name }) => ({
      title: t('common.areYouSure'),
      description: t('settings.servers.revokeConfirm', { name }),
      action: t('settings.servers.revoke'),
    }),
    describeFailure: () => t('settings.servers.revokeFailed'),
    remove: async ({ id }) => revokeKey(id),
  });

  const createKeyFor = (name: string) => {
    createKey.mutate({ name, role: 'behind-proxy', allowProxyCommands: false }, {
      onSuccess: (created) => {
        setIssued(created);
        setIssuedOpen(true);
      },
      onError: (error) => {
        toast({ title: t('toast.error'), description: t(createKeyErrorKey(error)), variant: 'destructive' });
      },
    });
  };

  return (
    <div className="space-y-5">
      {rows.some(needsServerKey) && <Notice variant="warning">{t('settings.servers.proxyServersNeedKeys')}</Notice>}
      {rows.length === 0 ? (
        <p className="flex items-center gap-2 py-4 text-sm text-muted-foreground">
          <Loader2 className="h-4 w-4 shrink-0 animate-spin" aria-hidden="true" />
          {t('settings.servers.waiting')}
        </p>
      ) : (
        <ListGroup title={t('settings.servers.listTitle')} count={rows.length} column={t('settings.servers.status')}>
          <ListRows>
            {rows.map((row) => (
              <ServerListRow
                key={row.id}
                row={row}
                creatingKey={createKey.isPending}
                onOpen={() => { setOpenedId(row.id); }}
                onCreateKey={createKeyFor}
                onRevoke={revocation.requestDeletion}
              />
            ))}
          </ListRows>
        </ListGroup>
      )}
      {opened !== undefined && <ServerDialog key={opened.id} row={opened} onClose={() => { setOpenedId(null); }} />}
      <IssuedServerKeyDialog issued={issued} open={issuedOpen} onClose={() => { setIssuedOpen(false); }} onClosed={() => { setIssued(null); }} />
      {revocation.dialog}
    </div>
  );
}

export default function ServersList() {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const keys = useServerKeys({ enabled: isSuperAdmin });
  const connections = useConnectedServers({ enabled: isSuperAdmin });
  const loads = [keys, connections];

  if (!isSuperAdmin) return null;
  if (keys.data === undefined || connections.data === undefined || !isSettingsLoadReady(loads)) {
    return <SettingsLoadPlaceholder loads={loads} failureMessage={t('settings.servers.loadFailed')} />;
  }
  return <Servers rows={serverRows(keys.data, connections.data)} />;
}
