import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { Button } from '@/components/ui/button';
import { keyByContent } from '@/components/ui/stable-keys';
import { SettingsSection } from '@/components/settings/layout/SettingsSections';
import { useConfirmation } from '@/hooks/use-confirmation';
import { toast } from '@/hooks/use-toast';
import { useCancelRollout, useContinueRollout, useRetryServerUpdates, type UpdateStatus } from '@/hooks/data/updates';
import { formatList } from '@/lib/list-format';
import {
  canRetryServers,
  listedServers,
  serverCondition,
  serversAheadOfPanel,
  serversLeftBehind,
  rolloutIsHeldBack,
  serverUpdateText,
  type ServerRollout,
  type ServerUpdate,
} from '@/lib/server-updates';
import { cn } from '@/lib/utils';
import { ServerName } from './ServerName';
import { serverContentKey, serverLabel } from './server-label';
import { updateErrorKey } from './update-errors';

function ServerRow({ server, status }: { server: ServerUpdate; status: UpdateStatus }) {
  const { t } = useTranslation();
  const condition = serverCondition(server, status);
  const text = serverUpdateText(server, condition);
  return (
    <li className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1 py-2">
      <ServerName server={server} />
      <span className={cn('break-words', condition === 'problem' ? 'text-destructive-text' : 'text-muted-foreground')}>
        {t(text.key, text.values)}
      </span>
    </li>
  );
}

function ServerActions({ status, rollout }: { status: UpdateStatus; rollout: ServerRollout | null }) {
  const { t, i18n } = useTranslation();
  const cancel = useCancelRollout();
  const proceed = useContinueRollout();
  const retry = useRetryServerUpdates();
  const confirmation = useConfirmation();
  const ahead = serversAheadOfPanel(status);
  const retryable = canRetryServers(status) || (rollout !== null && status.install.stage === 'failed');
  const pending = cancel.isPending || proceed.isPending || retry.isPending || status.install.stage === 'restarting';
  if (rollout === null && !retryable) return null;

  const named = (servers: readonly ServerUpdate[]) => formatList(servers.map((server) => serverLabel(server, t)), i18n.language);
  const reportFailure = {
    onError: (error: Error) => {
      toast({ title: t(updateErrorKey(error)), variant: 'destructive' });
    },
  };

  const cancelRollout = async (version: string) => {
    const confirmed = ahead.length === 0 || await confirmation.confirm({
      title: t('updates.rollout.cancelTitle', { version }),
      description: t('updates.rollout.cancelServers', { version: status.currentVersion, servers: named(ahead) }),
      action: t('updates.rollout.cancel'),
      destructive: true,
    });
    if (confirmed) cancel.mutate(undefined, reportFailure);
  };

  const continueRollout = async (version: string) => {
    const confirmed = await confirmation.confirm({
      title: t('updates.rollout.continueTitle'),
      description: t('updates.rollout.continueServers', { version, servers: named(serversLeftBehind(status)) }),
      action: t('updates.rollout.continue'),
    });
    if (confirmed) proceed.mutate(undefined, reportFailure);
  };

  return (
    <div className="flex flex-wrap gap-2">
      {retryable && (
        <Button variant="outline" disabled={pending} onClick={() => { retry.mutate(undefined, reportFailure); }}>
          {t('common.tryAgain')}
        </Button>
      )}
      {rollout !== null && rolloutIsHeldBack(status) && (
        <Button variant="outline" disabled={pending || !rollout.panelReady} onClick={() => { void continueRollout(rollout.version); }}>
          {t('updates.rollout.continue')}
        </Button>
      )}
      {rollout !== null && (
        <Button variant="outline" disabled={pending} onClick={() => { void cancelRollout(rollout.version); }}>
          {t('updates.rollout.cancel')}
        </Button>
      )}
      {confirmation.dialog}
    </div>
  );
}

function sectionTitle(rollout: ServerRollout | null, t: TFunction): string {
  return rollout === null ? t('settings.servers.listTitle') : t(`updates.rollout.${rollout.phase}`, { version: rollout.version });
}

export function ServerUpdates({ status }: { status: UpdateStatus }) {
  const { t } = useTranslation();
  const servers = listedServers(status);
  if (status.rollout === null && servers.length === 0) return null;
  return (
    <SettingsSection title={sectionTitle(status.rollout, t)}>
      {servers.length > 0 && (
        <ul className="divide-y text-sm">
          {keyByContent(servers, serverContentKey).map(({ key, item }) => <ServerRow key={key} server={item} status={status} />)}
        </ul>
      )}
      <ServerActions status={status} rollout={status.rollout} />
    </SettingsSection>
  );
}
