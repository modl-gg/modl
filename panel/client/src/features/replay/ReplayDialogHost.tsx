import { Suspense, lazy, useRef, useState, useSyncExternalStore, type MouseEvent, type RefObject } from 'react';
import { useTranslation } from 'react-i18next';
import { Share2, Tag } from 'lucide-react';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { MediaCopyLinkAction } from '@/features/media/MediaCopyLinkAction';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { PERMISSIONS, usePermissions } from '@/app/session/use-permissions';
import { REPLAY_COMPLETE_STATUS, useReplayMetadata } from '@/features/replay/replays';
import { toast } from '@/components/ui/use-toast';
import { useNavigationBlocker } from '@/lib/navigation/guarded-location';
import { ApiHttpError } from '@/api/http-error';
import type { ReplayLabelInput } from '@/features/replay/replay-api';
import { REPLAY_SEARCH_PARAM } from '@/features/replay/replay-reference';
import type { ReplayLabeling } from '@/replay-viewer/ui/ReplayViewer';
import { createLabelDraftStore, labelDraftsOf } from '@/replay-viewer/ui/labeling/label-drafts';
import { focusReplayWorld } from '@/replay-viewer/ui/stage/world-focus';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { DarkSpinner, DarkSurface, ReplayViewerSurface } from './ReplayViewerSurface';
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

  return (
    <div className="flex min-w-0 items-baseline gap-3">
      <DialogTitle className="truncate text-base">{replay?.targetName || t('replayViewer.title')}</DialogTitle>
      {details.length > 0 && <p className="hidden truncate text-xs text-muted-foreground sm:block">{details.join(' · ')}</p>}
    </div>
  );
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

function suppressWhileCaptured(event: KeyboardEvent): void {
  if (document.fullscreenElement instanceof Element || document.pointerLockElement instanceof Element) event.preventDefault();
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
    <Dialog open onOpenChange={(next) => { if (!next) void closeOnceConfirmed(releaseNavigation); }}>
      <DialogContent
        ref={contentRef}
        aria-describedby={undefined}
        className="flex h-dvh max-h-dvh w-screen max-w-none flex-col gap-0 overflow-hidden rounded-none border-0 p-0 sm:h-[88vh] sm:w-[90vw] sm:rounded-lg sm:border"
        onOpenAutoFocus={(event) => {
          event.preventDefault();
          contentRef.current?.focus({ preventScroll: true });
        }}
        onEscapeKeyDown={suppressWhileCaptured}
      >
        <header className="flex h-12 shrink-0 items-center justify-between gap-3 border-b pl-4 pr-12">
          <ReplayHeading replayId={replayId} />
          <div className="flex shrink-0 items-center gap-1">
            {canLabel && <LabelToggle open={labelView === 'open'} onToggle={toggleLabels} />}
            <MediaCopyLinkAction panelLink={panelLink} onMouseDown={keepFocus} />
            <ShareReplayAction replayId={replayId} shortcutScope={contentRef} />
          </div>
        </header>
        <div className="min-h-0 flex-1">
          <ReplayBody replayId={replayId} shortcutScope={contentRef} labeling={labeling} />
        </div>
        {confirmation.dialog}
      </DialogContent>
    </Dialog>
  );
}

export function ReplayDialogHost() {
  const { replayId, close, panelLink } = useReplayDialogParam();
  if (replayId === '') return null;
  return <ReplayDialog key={replayId} replayId={replayId} panelLink={panelLink} onClose={close} />;
}
