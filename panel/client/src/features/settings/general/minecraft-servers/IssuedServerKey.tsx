import { useTranslation } from 'react-i18next';

import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { Dialog, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Notice } from '@/components/ui/Notice';
import type { IssuedServerKey, ServerKeyRole } from '@/features/settings/general/minecraft-servers/server-keys';
import { apiErrorCode } from '@/api/http-error';
import {
  isPlainHttpToPublicHost,
  planConnectionUrl,
  renderConnectionSnippet,
  type ConnectionMode,
} from '@/features/settings/general/minecraft-servers/connection-snippet';
import { saveBlob } from '@/lib/browser/save-blob';

const MODE_BY_ROLE: Record<ServerKeyRole, ConnectionMode> = { 'behind-proxy': 'behind-proxy', core: 'remote' };
const CREATE_ERROR_KEYS: ReadonlyMap<string, string> = new Map([
  ['SERVER_KEY_LIMIT', 'settings.servers.limitReached'],
  ['SERVER_KEY_NAME_TAKEN', 'settings.servers.nameTaken'],
]);
const CONNECTION_FILE_NAME = 'connection.yml';

export function createKeyErrorKey(error: unknown): string {
  return CREATE_ERROR_KEYS.get(apiErrorCode(error) ?? '') ?? 'settings.servers.createFailed';
}

function downloadConnectionFile(content: string) {
  saveBlob(new Blob([`${content}\n`], { type: 'application/yaml' }), CONNECTION_FILE_NAME);
}

export function IssuedKeyConfiguration({ issued }: { issued: IssuedServerKey }) {
  const { t } = useTranslation();
  const { primary, sameMachine, loopbackOnly } = planConnectionUrl(issued.panelUrl, window.location.origin);
  const snippet = renderConnectionSnippet({ mode: MODE_BY_ROLE[issued.role], url: primary, apiKey: issued.secret });

  return (
    <div className="min-w-0 space-y-3">
      <Notice variant="info" announce>{t('settings.servers.secretShownOnce')}</Notice>
      <div className="flex items-start gap-2">
        <pre className="min-w-0 flex-1 overflow-x-auto rounded-md border bg-surface-2 p-3 text-xs font-mono" tabIndex={0}>
          <code>{snippet}</code>
        </pre>
        <CopyButton
          value={snippet}
          label={t('settings.servers.copySnippet')}
          failureMessage={t('settings.servers.copySnippetFailed')}
        />
      </div>
      <Button type="button" variant="secondary" size="sm" onClick={() => { downloadConnectionFile(snippet); }}>
        {t('settings.servers.downloadConnectionYml')}
      </Button>
      <p className="text-xs text-muted-foreground">{t('settings.servers.installHint')}</p>
      {sameMachine && (
        <p className="text-xs text-muted-foreground">{t('settings.servers.sameMachineHint', { url: sameMachine })}</p>
      )}
      {loopbackOnly && <Notice variant="warning">{t('settings.servers.loopbackWarning')}</Notice>}
      {isPlainHttpToPublicHost(primary) && <Notice variant="warning">{t('settings.servers.plainHttpWarning')}</Notice>}
    </div>
  );
}

interface IssuedServerKeyDialogProps {
  issued: IssuedServerKey | null;
  open: boolean;
  onClose: () => void;
  onClosed: () => void;
}

export function IssuedServerKeyDialog({ issued, open, onClose, onClosed }: IssuedServerKeyDialogProps) {
  return (
    <Dialog open={open && issued !== null} onOpenChange={(next) => { if (!next) onClose(); }}>
      <EditorDialogContent aria-describedby={undefined} onCloseAutoFocus={onClosed}>
        <DialogHeader>
          <DialogTitle>{issued?.name}</DialogTitle>
        </DialogHeader>
        {issued && <IssuedKeyConfiguration issued={issued} />}
      </EditorDialogContent>
    </Dialog>
  );
}
