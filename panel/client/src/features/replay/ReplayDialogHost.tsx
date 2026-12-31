import { Suspense, lazy, useRef, useState, useSyncExternalStore, type MouseEvent, type RefObject } from 'react';
import { useTranslation } from 'react-i18next';
import { Download, Share2, Tag } from 'lucide-react';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { DarkSpinner, DarkSurface } from '@/features/media/DarkSurface';
import { MediaCopyLinkAction } from '@/features/media/MediaCopyLinkAction';
import { ViewerDialog, ViewerHeading } from '@/features/media/ViewerDialog';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { REPLAY_COMPLETE_STATUS, useReplayMetadata } from '@/features/replay/replays';
import { toast } from '@/components/ui/use-toast';
import { saveUrl } from '@/lib/browser/save-blob';
import { useNavigationBlocker } from '@/lib/navigation/guarded-location';
import { ApiHttpError } from '@/api/http-error';
import type { ReplayLabelInput } from '@/features/replay/replay-api';
import { REPLAY_SEARCH_PARAM } from '@/features/replay/replay-reference';
import type { ReplayLabeling } from '@/replay-viewer/ui/ReplayViewer';
import { createLabelDraftStore, labelDraftsOf } from '@/replay-viewer/ui/labeling/label-drafts';
import { focusReplayWorld } from '@/replay-viewer/ui/stage/world-focus';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { ReplayViewerSurface } from './ReplayViewerSurface';
import { useReplayDialogParam } from './use-replay-dialog';

const MediaShareDialog = lazy(async () => import('@/features/media/MediaShareDialog').then((module) => ({ default: module.MediaShareDialog })));

const HTTP_FORBIDDEN = 403;
const REPLAY_DIALOG_PARAMS: readonly string[] = [REPLAY_SEARCH_PARAM];

type LabelView = 'unmounted' | 'open' | 'hidden';

function keepFocus(event: MouseEvent): void {
  event.preventDefault();
}

function useEditableLabels(replayId: string): readonly ReplayLabelInput[] | null {
  const { hasPermission } = usePermissions();
  const { data } = useReplayMetadata(replayId);
  return hasPermission(PERMISSIONS.PUNISHMENT_MODIFY) && data?.status === REPLAY_COMPLETE_STATUS ? data.labels : null;
}

function MetadataFailure({ error, onRetry }: { readonly error: unknown; readonly onRetry: () => void }) {
  const { t } = useTranslation();
  if (error instanceof ApiHttpError && error.status === HTTP_FORBIDDEN) return <DarkSurface>{t('replayViewer.failure.noAccess')}</DarkSurface>;
  return (
    <DarkSurface>
      {t('replayViewer.failure.failed')}
      <Button type="button" variant="secondary" size="sm" onClick={onRetry}>{t('common.retry')}</Button>
    </DarkSurface>
  );
}

interface ReplayBodyProps {
  readonly replayId: string;
  readonly shortcutScope: RefObject<HTMLElement | null>;
  readonly labeling: ReplayLabeling | null;
}

function ReplayBody({ replayId, shortcutScope, labeling }: ReplayBodyProps) {
  const { t } = useTranslation();
  const metadata = useReplayMetadata(replayId);
  const [attempt, setAttempt] = useState(0);
  const [retryPending, setRetryPending] = useState(false);
  const replay = metadata.data;
  const failedLast = metadata.isError && metadata.errorUpdatedAt >= metadata.dataUpdatedAt;

  const refetch = () => {
    setRetryPending(true);
    void metadata.refetch().then((result) => {
      setRetryPending(false);
      if (result.isSuccess) setAttempt((value) => value + 1);
    });
  };

  if (retryPending || (metadata.isFetching && !metadata.isFetchedAfterMount)) return <DarkSpinner />;
  if (failedLast) return <MetadataFailure error={metadata.error} onRetry={refetch} />;
  if (replay === undefined) return <DarkSpinner />;
  if (replay === null) return <DarkSurface>{t('replayViewer.failure.replayMissing')}</DarkSurface>;
  if (replay.status !== REPLAY_COMPLETE_STATUS) return <DarkSurface>{t('replayViewer.failure.processing')}</DarkSurface>;

  return (
    <ReplayViewerSurface
      attempt={attempt}
      resetKey={replayId}
      source={{ replayUrl: replay.replayUrl, access: 'panel', minecraftVersion: replay.mcVersion, formatVersion: replay.formatVersion }}
      shortcutScope={shortcutScope}
      labeling={labeling}
      onRetry={refetch}
    />
  );
}

function ReplayHeading({ replayId }: { readonly replayId: string }) {
  const { t } = useTranslation();
  const { data } = useReplayMetadata(replayId);
  const replay = data ?? null;
  const details = replay === null ? [] : [formatDateWithTime(new Date(replay.createdAt)), replay.mcVersion].filter((part) => part !== '');

  return <ViewerHeading title={replay?.targetName || t('replayViewer.title')} details={details} />;
}

function ShareReplayAction({ replayId, shortcutScope }: { readonly replayId: string; readonly shortcutScope: RefObject<HTMLElement | null> }) {
  const { t } = useTranslation();
  const { hasPermission } = usePermissions();
  const { data } = useReplayMetadata(replayId);
  const [open, setOpen] = useState(false);
  if (!hasPermission(PERMISSIONS.REPLAY_SHARE) || data?.status !== REPLAY_COMPLETE_STATUS) return null;
  return (
    <>
      <IconAction icon={Share2} label={t('media.share.title.replay')} onMouseDown={keepFocus} onClick={() => { setOpen(true); }} />
      {open && (
        <ErrorBoundary
          resetKey={replayId}
          onFailed={() => {
            setOpen(false);
            toast({ title: t('pages.routeLoadFailed'), variant: 'destructive' });
          }}
        >
          <Suspense fallback={null}>
            <MediaShareDialog
              kind="replay"
              mediaId={replayId}
              open
              onOpenChange={setOpen}
              onCloseAutoFocus={(event) => {
                event.preventDefault();
                focusReplayWorld(shortcutScope.current);
              }}
            />
          </Suspense>
        </ErrorBoundary>
      )}
    </>
  );
}

function DownloadReplayAction({ replayId }: { readonly replayId: string }) {
  const { t } = useTranslation();
  const { data } = useReplayMetadata(replayId);
  if (data?.status !== REPLAY_COMPLETE_STATUS) return null;
  return (
    <IconAction
      icon={Download}
      label={t('replayViewer.download')}
      onMouseDown={keepFocus}
      onClick={() => { saveUrl(data.replayUrl); }}
    />
  );
}

function LabelToggle({ open, onToggle }: { readonly open: boolean; readonly onToggle: () => void }) {
  const { t } = useTranslation();
  return (
    <IconAction
      icon={Tag}
      label={t('replayViewer.labels.title')}
      aria-pressed={open}
      className={open ? 'bg-muted text-foreground' : undefined}
      onMouseDown={keepFocus}
      onClick={onToggle}
    />
  );
}

interface ReplayDialogProps {
  readonly replayId: string;
  readonly panelLink: string;
  readonly onClose: () => void;
}

function ReplayDialog({ replayId, panelLink, onClose }: ReplayDialogProps) {
  const { t } = useTranslation();
  const contentRef = useRef<HTMLDivElement>(null);
  const savedLabels = useEditableLabels(replayId);
  const canLabel = savedLabels !== null;
  const [labelView, setLabelView] = useState<LabelView>('unmounted');
  const [draftStore] = useState(createLabelDraftStore);
  const edited = useSyncExternalStore(draftStore.subscribe, draftStore.edited);
  const guarded = canLabel && edited;
  const confirmation = useConfirmation();

  const hideLabels = () => {
    setLabelView('hidden');
    focusReplayWorld(contentRef.current);
  };
  const toggleLabels = () => {
    if (labelView === 'open') {
      hideLabels();
      return;
    }
    if (labelView === 'unmounted' && savedLabels !== null) draftStore.load(labelDraftsOf(savedLabels));
    setLabelView('open');
  };
  const discardFailedLabels = () => {
    setLabelView('unmounted');
    toast({ title: t('pages.routeLoadFailed'), variant: 'destructive' });
  };
  const labeling: ReplayLabeling | null = canLabel && labelView !== 'unmounted'
    ? { replayId, open: labelView === 'open', store: draftStore, onClose: hideLabels, onFailed: discardFailedLabels }
    : null;

  const closeOnceConfirmed = async (release: () => void) => {
    const confirmed = !guarded || await confirmation.confirm({
      title: t('replayViewer.labels.discardTitle'),
      description: t('replayViewer.labels.discardDescription'),
      action: t('replayViewer.labels.discard'),
      destructive: true,
    });
    if (!confirmed) return;
    release();
    onClose();
  };

  const releaseNavigation = useNavigationBlocker(guarded, (release) => { void closeOnceConfirmed(release); }, REPLAY_DIALOG_PARAMS);

  return (
    <ViewerDialog
      contentRef={contentRef}
      heading={<ReplayHeading replayId={replayId} />}
      actions={(
        <>
          {canLabel && <LabelToggle open={labelView === 'open'} onToggle={toggleLabels} />}
          <MediaCopyLinkAction panelLink={panelLink} onMouseDown={keepFocus} />
          <DownloadReplayAction replayId={replayId} />
          <ShareReplayAction replayId={replayId} shortcutScope={contentRef} />
        </>
      )}
      onClose={() => { void closeOnceConfirmed(releaseNavigation); }}
    >
      <ReplayBody replayId={replayId} shortcutScope={contentRef} labeling={labeling} />
      {confirmation.dialog}
    </ViewerDialog>
  );
}

export function ReplayDialogHost() {
  const { replayId, close, panelLink } = useReplayDialogParam();
  if (replayId === '') return null;
  return <ReplayDialog key={replayId} replayId={replayId} panelLink={panelLink} onClose={close} />;
}
