import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Notice } from '@/components/ui/notice';
import { keyByContent } from '@/components/ui/stable-keys';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { toast } from '@/hooks/use-toast';
import { useInstallUpdate, type AvailableUpdate, type UpdateStatus } from '@/hooks/data/updates';
import { serversToUpdate, type ServerUpdate } from '@/lib/server-updates';
import { ServerName } from './ServerName';
import { serverContentKey } from './server-label';
import { updateErrorKey } from './update-errors';

interface UpdateNowDialogProps {
  status: UpdateStatus;
  release: AvailableUpdate;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

function ServersToUpdate({ servers }: { servers: readonly ServerUpdate[] }) {
  const { t } = useTranslation();
  return (
    <div className="space-y-1 text-sm">
      <p>{t('updates.dialog.servers')}</p>
      <ul className="max-h-40 overflow-y-auto">
        {keyByContent(servers, serverContentKey).map(({ key, item }) => (
          <li key={key} className="py-0.5"><ServerName server={item} /></li>
        ))}
      </ul>
    </div>
  );
}

export function UpdateNowDialog({ status, release, open, onOpenChange }: UpdateNowDialogProps) {
  const { t } = useTranslation();
  const install = useInstallUpdate();
  const servers = serversToUpdate(status.servers, release.version);
  const waitsForServers = release.availability === 'withServers' && servers.length > 0;

  const confirm = () => {
    install.mutate({ version: release.version }, {
      onSuccess: () => {
        onOpenChange(false);
      },
      onError: (error) => {
        toast({ title: t(updateErrorKey(error)), variant: 'destructive' });
      },
    });
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('updates.dialog.title', { version: release.version })}</DialogTitle>
          <DialogDescription>{t(waitsForServers ? 'updates.dialog.serversFirst' : 'updates.dialog.downtime')}</DialogDescription>
        </DialogHeader>
        {status.preUpdateBackup ? (
          <p className="text-sm">{t('updates.dialog.backup', { version: status.currentVersion })}</p>
        ) : (
          <Notice variant="warning">{t('updates.dialog.backupDisabled')}</Notice>
        )}
        {servers.length > 0 && <ServersToUpdate servers={servers} />}
        <DialogFooter>
          <Button
            variant="outline"
            onClick={() => {
              onOpenChange(false);
            }}
          >
            {t('common.cancel')}
          </Button>
          <Button onClick={confirm} disabled={install.isPending}>
            {install.isPending && <Loader2 className="mr-2 h-4 w-4 animate-spin" aria-hidden="true" />}
            {t(waitsForServers ? 'updates.banner.updateNow' : 'updates.dialog.confirm')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
