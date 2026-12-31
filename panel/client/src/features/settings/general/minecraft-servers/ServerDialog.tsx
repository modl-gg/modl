import { useId, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { toast } from '@/components/ui/use-toast';
import { useSetProxyCommandsAllowed, type ServerKey } from '@/features/settings/general/minecraft-servers/server-keys';
import { lastUsedAt, type ServerRow } from '@/features/settings/general/minecraft-servers/server-rows';
import type { ConnectedServer } from '@/features/settings/general/minecraft-servers/servers';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { SwitchRow } from '../../layout/SettingFields';
import { KEY_ROLE_KEYS, serverRowName, voicePluginLabel } from './server-details';

function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex items-baseline justify-between gap-4 text-sm">
      <dt className="shrink-0 font-medium">{label}</dt>
      <dd className="min-w-0 break-words text-right text-muted-foreground">{children}</dd>
    </div>
  );
}

function ConnectionDetails({ connections }: { connections: readonly ConnectedServer[] }) {
  const { t } = useTranslation();
  const versions = new Set(connections.map((connection) => connection.pluginVersion || t('common.unknown')));
  const voicePlugins = new Set(connections.flatMap((connection) => connection.features?.voicePlugins ?? []).map((plugin) => voicePluginLabel(plugin, t)));
  return (
    <>
      {versions.size > 0 && <Detail label={t('settings.servers.modlVersion')}>{[...versions].join(', ')}</Detail>}
      {voicePlugins.size > 0 && <Detail label={t('settings.pages.voiceChat')}>{[...voicePlugins].join(', ')}</Detail>}
    </>
  );
}

interface ProxyCommandsFormProps {
  serverKey: ServerKey;
  setAllowed: ReturnType<typeof useSetProxyCommandsAllowed>;
  onClose: () => void;
}

function ProxyCommandsForm({ serverKey, setAllowed, onClose }: ProxyCommandsFormProps) {
  const { t } = useTranslation();
  const switchId = useId();
  const [draftAllowed, setDraftAllowed] = useState(serverKey.allowProxyCommands);

  const save = () => {
    setAllowed.mutate({ id: serverKey.id, allowed: draftAllowed }, {
      onSuccess: onClose,
      onError: () => {
        toast({ title: t('toast.saveFailed'), description: t('settings.servers.proxyCommandsFailed'), variant: 'destructive' });
      },
    });
  };

  return (
    <>
      <SwitchRow
        id={switchId}
        label={t('settings.servers.allowProxyCommands')}
        hint={t('settings.servers.allowProxyCommandsHint')}
        checked={draftAllowed}
        disabled={setAllowed.isPending}
        onChange={setDraftAllowed}
      />
      <DialogFooter className="mt-4">
        <Button variant="secondary" disabled={setAllowed.isPending} onClick={onClose}>{t('common.cancel')}</Button>
        <Button disabled={setAllowed.isPending || draftAllowed === serverKey.allowProxyCommands} onClick={save}>{t('common.save')}</Button>
      </DialogFooter>
    </>
  );
}

export function ServerDialog({ row, onClose }: { row: ServerRow; onClose: () => void }) {
  const { t } = useTranslation();
  const { serverKey, proxied, connections } = row;
  const lastUsed = lastUsedAt(row);
  const setAllowed = useSetProxyCommandsAllowed();
  return (
    <Dialog open onOpenChange={(open) => { if (!open && !setAllowed.isPending) onClose(); }}>
      <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle className="break-words">{serverRowName(row, t)}</DialogTitle>
        </DialogHeader>
        <dl className="space-y-3">
          {serverKey !== null && <Detail label={t('settings.servers.type')}>{t(KEY_ROLE_KEYS[serverKey.role])}</Detail>}
          {proxied !== null && proxied.address !== '' && <Detail label={t('settings.servers.address')}>{proxied.address}</Detail>}
          <ConnectionDetails connections={connections} />
          {lastUsed !== null && <Detail label={t('settings.servers.lastUsed')}>{formatDateWithTime(lastUsed)}</Detail>}
        </dl>
        {serverKey?.role === 'behind-proxy' && <ProxyCommandsForm serverKey={serverKey} setAllowed={setAllowed} onClose={onClose} />}
      </EditorDialogContent>
    </Dialog>
  );
}
