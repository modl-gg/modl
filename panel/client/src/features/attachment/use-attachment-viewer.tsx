import { Suspense, lazy, useMemo, useState, type ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { useMediaTrustPolicy } from '@/features/media/use-media-upload';
import { saveUrl } from '@/lib/browser/save-blob';
import { openExternalUrl } from '@/lib/utils';
import { isFileGone } from './file-presence';
import { useLeavePrompt } from './use-leave-prompt';
import { attachmentTarget, type AttachmentFile, type AttachmentTarget, type PreviewableFile } from './attachment-target';

const AttachmentDialog = lazy(async () => import('./viewer/AttachmentDialog'));

export interface AttachmentViewer {
  readonly targets: readonly AttachmentTarget[];
  readonly open: (target: AttachmentTarget) => void;
  readonly dialog: ReactElement;
}

function previewablesIn(targets: readonly AttachmentTarget[]): readonly PreviewableFile[] {
  const byUrl = new Map(targets.flatMap((target) => (target.action === 'preview' ? [[target.file.url, target.file] as const] : [])));
  return [...byUrl.values()];
}

export function useAttachmentViewer(files: readonly AttachmentFile[]): AttachmentViewer {
  const { t } = useTranslation();
  const policy = useMediaTrustPolicy();
  const confirmation = useConfirmation();
  const leavePrompt = useLeavePrompt();
  const [shownUrl, setShownUrl] = useState<string | null>(null);
  const targets = useMemo(() => files.map((file) => attachmentTarget(file, policy)), [files, policy]);
  const previewables = useMemo(() => previewablesIn(targets), [targets]);
  const shown = previewables.find((file) => file.url === shownUrl);

  const confirmDownload = async ({ name, downloadUrl }: Pick<PreviewableFile, 'name' | 'downloadUrl'>) => {
    if (await isFileGone(downloadUrl)) {
      toast({ title: t('attachment.missing'), variant: 'destructive' });
      return;
    }
    const confirmed = await confirmation.confirm({
      title: t('attachment.downloadTitle', { name }),
      description: t('attachment.downloadWarning'),
      action: t('attachment.download'),
    });
    if (confirmed) saveUrl(downloadUrl, name);
  };

  const askToDownload = (file: Pick<PreviewableFile, 'name' | 'downloadUrl'>) => { void confirmDownload(file); };

  const open = (target: AttachmentTarget) => {
    switch (target.action) {
      case 'preview':
        setShownUrl(target.file.url);
        return;
      case 'download':
        askToDownload(target);
        return;
      case 'leave':
        void leavePrompt.askToLeave(target.url);
        return;
      case 'visit':
        openExternalUrl(target.url);
        return;
      case 'none':
        return;
    }
  };

  const close = () => { setShownUrl(null); };
  const dialog = (
    <>
      {shown !== undefined && (
        <ErrorBoundary
          resetKey="attachment"
          onFailed={() => {
            close();
            toast({ title: t('pages.routeLoadFailed'), variant: 'destructive' });
          }}
        >
          <Suspense fallback={null}>
            <AttachmentDialog
              files={previewables}
              file={shown}
              onShow={(file) => { setShownUrl(file.url); }}
              onUnsafeDownload={askToDownload}
              onClose={close}
            />
          </Suspense>
        </ErrorBoundary>
      )}
      {confirmation.dialog}
      {leavePrompt.dialog}
    </>
  );

  return { targets, open, dialog };
}
