import { useLayoutEffect, type ReactNode, type RefObject } from 'react';
import { useTranslation } from 'react-i18next';
import { ChevronLeft, ChevronRight, Maximize, Minimize } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { fullscreenAvailable, useIsFullscreen } from '@/lib/browser/fullscreen';
import { cn } from '@/lib/utils';
import { useStageShortcuts } from './use-stage-shortcuts';

export interface FileSteps {
  readonly position: number;
  readonly count: number;
  readonly step: (direction: 1 | -1) => void;
}

export interface FailedPreview {
  readonly downloadUrl: string;
  readonly onShown: () => void;
  readonly onDownload: () => void;
}

export interface StageContext {
  readonly scope: RefObject<HTMLElement | null>;
  readonly frame: RefObject<HTMLElement | null>;
  readonly files: FileSteps;
  readonly failure: FailedPreview;
}

interface ViewerStageProps extends Omit<StageContext, 'failure'> {
  readonly arrowsStepFiles?: boolean;
  readonly controls?: ReactNode;
  readonly trailingControls?: ReactNode;
  readonly track?: ReactNode;
  readonly children: ReactNode;
}

export function focusStage(element: HTMLElement | null): void {
  element?.focus({ preventScroll: true });
}

function toggleFullscreen(element: HTMLElement | null): void {
  if (!fullscreenAvailable()) return;
  if (document.fullscreenElement instanceof Element) void document.exitFullscreen().catch(() => undefined);
  else if (element !== null) {
    if (!element.contains(document.activeElement)) focusStage(element);
    void element.requestFullscreen().catch(() => undefined);
  }
}

export function StageLabel({ children }: { readonly children: ReactNode }) {
  return <span className="shrink-0 whitespace-nowrap px-1 text-sm tabular-nums text-muted-foreground">{children}</span>;
}

function FileStepButtons({ position, count, step }: FileSteps) {
  const { t } = useTranslation();
  return (
    <>
      <IconAction icon={ChevronLeft} label={t('attachment.previousFile')} disabled={position === 0} onClick={() => { step(-1); }} />
      <StageLabel>{`${position + 1} / ${count}`}</StageLabel>
      <IconAction icon={ChevronRight} label={t('attachment.nextFile')} disabled={position === count - 1} onClick={() => { step(1); }} />
    </>
  );
}

export function ViewerStage({ scope, frame, files, arrowsStepFiles = false, controls, track, trailingControls, children }: ViewerStageProps) {
  const { t } = useTranslation();
  const fullscreen = useIsFullscreen();

  useLayoutEffect(() => {
    const focused = document.activeElement;
    if (focused instanceof HTMLButtonElement && focused.disabled && frame.current?.contains(focused)) focusStage(frame.current);
  });

  useStageShortcuts(scope, (key, { repeat }) => {
    switch (key) {
      case 'f':
        if (!repeat) toggleFullscreen(frame.current);
        return true;
      case 'n':
        files.step(1);
        return true;
      case 'p':
        files.step(-1);
        return true;
      case 'ArrowRight':
        if (arrowsStepFiles) files.step(1);
        return arrowsStepFiles;
      case 'ArrowLeft':
        if (arrowsStepFiles) files.step(-1);
        return arrowsStepFiles;
      default:
        return false;
    }
  });

  return (
    <div className="flex h-full w-full flex-col bg-background text-foreground">
      <div className="relative min-h-0 flex-1 overflow-hidden">{children}</div>
      <div className="flex shrink-0 select-none flex-wrap items-center gap-1 px-3 py-2">
        {files.count > 1 && <FileStepButtons {...files} />}
        {controls}
        <div className={cn('min-w-0 flex-1', track !== undefined && 'flex items-center gap-3 px-2 max-sm:order-first max-sm:basis-full max-sm:py-2')}>{track}</div>
        {trailingControls}
        <IconAction
          icon={fullscreen ? Minimize : Maximize}
          label={fullscreen ? t('replayViewer.exitFullscreen') : t('replayViewer.fullscreen')}
          className="max-sm:hidden"
          disabled={!fullscreenAvailable()}
          onClick={() => { toggleFullscreen(frame.current); }}
        />
      </div>
    </div>
  );
}
