import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { KeyRound, Loader2, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { Label } from '@/components/ui/Label';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';
import { Notice } from '@/components/ui/Notice';
import { StatusBadge } from '@/components/ui/StatusBadge';
import { Switch } from '@/components/ui/Switch';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { usePermissions } from '@/app/session/use-permissions';
import { toast } from '@/components/ui/use-toast';
import {
  useConnectedServers,
  type ConnectedServer,
  type ServerVersionCompatibility,
  type VoicePlugin,
  type VoicePluginName,
} from '@/features/settings/general/minecraft-servers/servers';
import {
  useCreateServerKey,
  useRevokeServerKey,
  useServerKeys,
  useSetProxyCommandsAllowed,
  type IssuedServerKey,
  type ServerKey,
  type ServerKeyRole,
} from '@/features/settings/general/minecraft-servers/server-keys';
import { platformLabel } from '@/features/update/platform-labels';
import { isRowConnected, lastUsedAt, needsServerKey, serverRows, type ServerRow } from '@/features/settings/general/minecraft-servers/server-rows';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { createKeyErrorKey, IssuedServerKeyDialog } from './IssuedServerKey';

const KEY_ROLE_KEYS: Record<ServerKeyRole, string> = {
  'behind-proxy': 'settings.servers.roleBehindProxy',
  core: 'settings.servers.roleCore',
};

const COMPATIBILITY_KEYS: Record<ServerVersionCompatibility, string | null> = {
  compatible: null,
  'plugin-older': 'settings.servers.compatibilityPluginOlder',
  'server-older': 'settings.servers.compatibilityServerOlder',
  unknown: null,
};

const VOICE_PLUGIN_KEYS: Record<VoicePluginName, string> = {
  'simple-voice-chat': 'settings.servers.voicePlugin.simpleVoiceChat',
  'plasmo-voice': 'settings.servers.voicePlugin.plasmoVoice',
};

function voicePluginLabel(plugin: VoicePlugin, t: TFunction): string {
  const name = t(VOICE_PLUGIN_KEYS[plugin.name]);
  return plugin.version === '' ? name : t('settings.servers.voicePluginVersion', { name, version: plugin.version });
}

function compatibilityKey(connection: ConnectedServer): string | null {
  if (connection.role === 'refused' && connection.compatibility === 'unknown') return 'settings.servers.compatibilityUnknown';
  return COMPATIBILITY_KEYS[connection.compatibility];
}

function ConnectionDetails({ connection }: { connection: ConnectedServer }) {
  const { t } = useTranslation();
  const issueKey = compatibilityKey(connection);
  const parts = [
    connection.platform === '' ? null : platformLabel(connection.platform, t),
    t('settings.servers.pluginVersionValue', { version: connection.pluginVersion || t('common.unknown') }),
    connection.serverVersion === '' ? null : connection.serverVersion,
    t('settings.servers.playersOnline', { number: connection.onlinePlayers }),
    ...(connection.features?.voicePlugins ?? []).map((plugin) => voicePluginLabel(plugin, t)),
  ].filter((part) => part !== null);

  return (
    <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
      <span className="break-all">{parts.join(' · ')}</span>
      {connection.role === 'refused' && <span className="text-destructive-text">{t('settings.servers.refused')}</span>}
      {issueKey !== null && <span className="text-destructive-text">{t(issueKey)}</span>}
    </div>
  );
}

function RevokeKeyButton({ serverKey }: { serverKey: ServerKey }) {
  const { t } = useTranslation();
  const revokeKey = useRevokeServerKey();
  const confirmation = useConfirmation();

  const revoke = async () => {
    const confirmed = await confirmation.confirm({
      title: t('common.areYouSure'),
      description: t('settings.servers.revokeConfirm', { name: serverKey.name }),
      action: t('settings.servers.revoke'),
      destructive: true,
    });
    if (!confirmed) return;
    revokeKey.mutate(serverKey.id, {
      onError: () => {
        toast({ title: t('toast.error'), description: t('settings.servers.revokeFailed'), variant: 'destructive' });
      },
    });
  };

  return (
    <>
      <IconAction icon={Trash2} label={t('settings.servers.revoke')} destructive disabled={revokeKey.isPending} onClick={() => { void revoke(); }} />
      {confirmation.dialog}
    </>
  );
}

function ProxyCommandsSwitch({ serverKey }: { serverKey: ServerKey }) {
  const { t } = useTranslation();
  const setAllowed = useSetProxyCommandsAllowed();
  const inputId = `server-key-proxy-commands-${serverKey.id}`;

  const change = (allowed: boolean) => {
    setAllowed.mutate({ id: serverKey.id, allowed }, {
      onError: () => {
        toast({ title: t('toast.error'), description: t('settings.servers.proxyCommandsFailed'), variant: 'destructive' });
      },
    });
  };

  return (
    <div className="flex items-center gap-2">
      <Switch id={inputId} checked={serverKey.allowProxyCommands} disabled={setAllowed.isPending} onCheckedChange={change} />
      <Label htmlFor={inputId} className="text-sm font-normal">{t('settings.servers.allowProxyCommands')}</Label>
    </div>
  );
}

function LastUsed({ at }: { at: string }) {
  const { t } = useTranslation();
  return <p className="text-xs text-muted-foreground">{t('settings.servers.keyLastSeen', { time: formatDateWithTime(at) })}</p>;
}

interface KeyCreation {
  pending: boolean;
  create: (name: string) => void;
}

function ServerRowItem({ row, keyCreation }: { row: ServerRow; keyCreation: KeyCreation }) {
  const { t } = useTranslation();
  const { serverKey, proxied, connections } = row;
  const name = serverKey?.name ?? proxied?.name ?? connections[0]?.name ?? '';
  const connected = isRowConnected(row);
  const lastUsed = lastUsedAt(row);
  const hasDetails = connections.length > 0 || lastUsed !== null || serverKey?.role === 'behind-proxy';

  return (
    <li className="space-y-2 px-4 py-3">
      <div className="flex min-h-8 flex-wrap items-center gap-x-3 gap-y-1">
        <span className="break-all text-sm font-medium">{name || t('settings.servers.unnamed')}</span>
        {serverKey !== null && <span className="text-xs text-muted-foreground">{t(KEY_ROLE_KEYS[serverKey.role])}</span>}
        {proxied !== null && proxied.address !== '' && (
          <span className="break-all font-mono text-xs text-muted-foreground">{proxied.address}</span>
        )}
        <div className="ml-auto flex items-center gap-2">
          {needsServerKey(row) ? (
            <Button
              size="sm"
              disabled={keyCreation.pending}
              onClick={() => { keyCreation.create(row.proxied.name); }}
            >
              <KeyRound aria-hidden="true" />
              {t('settings.servers.create')}
            </Button>
          ) : (
            <StatusBadge intent={connected ? 'success' : 'neutral'}>
              {t(connected ? 'settings.servers.connected' : 'settings.servers.notConnected')}
            </StatusBadge>
          )}
          {serverKey !== null && <RevokeKeyButton serverKey={serverKey} />}
        </div>
      </div>
      {hasDetails && (
        <div className="space-y-2">
          {connections.map((connection) => (
            <ConnectionDetails key={connection.instanceId || connection.name} connection={connection} />
          ))}
          {lastUsed !== null && <LastUsed at={lastUsed} />}
          {serverKey?.role === 'behind-proxy' && <ProxyCommandsSwitch serverKey={serverKey} />}
        </div>
      )}
    </li>
  );
}

export default function ServersList() {
  const { t } = useTranslation();
  const { isSuperAdmin } = usePermissions();
  const keys = useServerKeys({ enabled: isSuperAdmin });
  const connections = useConnectedServers({ enabled: isSuperAdmin });
  const createKey = useCreateServerKey();
  const [issued, setIssued] = useState<IssuedServerKey | null>(null);
  const [issuedOpen, setIssuedOpen] = useState(false);
  const keyCreation: KeyCreation = {
    pending: createKey.isPending,
    create: (name) => {
      createKey.mutate({ name, role: 'behind-proxy', allowProxyCommands: false }, {
        onSuccess: (created) => {
          setIssued(created);
          setIssuedOpen(true);
        },
        onError: (error) => {
          toast({ title: t('toast.error'), description: t(createKeyErrorKey(error)), variant: 'destructive' });
        },
      });
    },
  };

  if (!isSuperAdmin) return null;

  const renderBody = () => {
    if (keys.isLoading || connections.isLoading) {
      return (
        <div className="flex justify-center py-4">
          <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
        </div>
      );
    }
    if (keys.data === undefined || connections.data === undefined) {
      return <Notice variant="error" announce>{t('settings.servers.loadFailed')}</Notice>;
    }
    const rows = serverRows(keys.data, connections.data);
    if (rows.length === 0) {
      return (
        <p className="flex items-center gap-2 py-4 text-sm text-muted-foreground">
          <Loader2 className="h-4 w-4 shrink-0 animate-spin" aria-hidden="true" />
          {t('settings.servers.waiting')}
        </p>
      );
    }
    return (
      <div className="space-y-3">
        {rows.some(needsServerKey) && <Notice variant="warning">{t('settings.servers.proxyServersNeedKeys')}</Notice>}
        <ul className="divide-y rounded-md border">
          {rows.map((row) => <ServerRowItem key={row.id} row={row} keyCreation={keyCreation} />)}
        </ul>
      </div>
    );
  };

  return (
    <section aria-label={t('settings.servers.listTitle')}>
      {renderBody()}
      <IssuedServerKeyDialog issued={issued} open={issuedOpen} onClose={() => { setIssuedOpen(false); }} onClosed={() => { setIssued(null); }} />
    </section>
  );
}
