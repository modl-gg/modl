import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { Button } from '@/components/ui/Button';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { useCancelRollout, useContinueRollout, useRetryServerUpdates, type UpdateStatus } from '@/features/update/updates';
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
} from '@/features/update/server-updates';
import { cn } from '@/lib/utils';
import { serverDetails, serverLabel } from './server-label';
import { updateErrorKey } from './update-errors';

function ServerRow({ server, status }: { server: ServerUpdate; status: UpdateStatus }) {
  const { t } = useTranslation();
  const condition = serverCondition(server, status);
  const text = serverUpdateText(server, condition);
  return (
    <ListRow
      title={serverLabel(server, t)}
      description={serverDetails(server, t)}
      column={<span className={cn(condition === 'problem' && 'text-destructive-text')}>{t(text.key, text.values)}</span>}
    />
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
        <Button variant="secondary" disabled={pending} onClick={() => { retry.mutate(undefined, reportFailure); }}>
          {t('common.tryAgain')}
        </Button>
      )}
      {rollout !== null && rolloutIsHeldBack(status) && (
        <Button variant="secondary" disabled={pending || !rollout.panelReady} onClick={() => { void continueRollout(rollout.version); }}>
          {t('updates.rollout.continue')}
        </Button>
      )}
      {rollout !== null && (
        <Button variant="secondary" disabled={pending} onClick={() => { void cancelRollout(rollout.version); }}>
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
    <div className="space-y-5">
      <ListGroup
        title={sectionTitle(status.rollout, t)}
        count={status.rollout === null ? servers.length : undefined}
        column={servers.length > 0 ? t('settings.servers.status') : undefined}
      >
        <ListRows>
          {servers.map((server) => <ServerRow key={server.id} server={server} status={status} />)}
        </ListRows>
      </ListGroup>
      <ServerActions status={status} rollout={status.rollout} />
    </div>
  );
}
