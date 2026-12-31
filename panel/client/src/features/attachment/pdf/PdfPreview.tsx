import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { useElementSize } from '@/lib/browser/use-element-size';
import { AttachmentTooLargeError, readAttachment } from '../attachment-bytes';
import type { PreviewableFile } from '../attachment-target';
import { PreviewFailure, type PreviewProblem } from '../viewer/PreviewFailure';
import { StageSpinner } from '../viewer/StageSpinner';
import { focusStage, StageLabel, ViewerStage, type StageContext } from '../viewer/ViewerStage';
import { ZoomButtons } from '../viewer/ZoomButtons';
import { ZOOM_STEP } from '../viewer/image-view';
import { useStageShortcuts } from '../viewer/use-stage-shortcuts';
import { useWheelZoom } from '../viewer/use-wheel-zoom';
import { openPdf, type PdfPage } from './pdf-document';
import { currentPage, fittedPdfScale, isScrolledToEnd, layoutPages, MAX_PDF_SCALE, MIN_PDF_SCALE, offsetOf, PAGE_GAP, positionAt, type PageLayout, type PagePosition } from './pdf-layout';
import { PdfPageView } from './PdfPageView';

const MAX_PDF_BYTES = 50 * 1024 * 1024;
const TOP: PagePosition = { page: 0, fraction: 0 };

type PdfState =
  | { readonly phase: 'loading' }
  | { readonly phase: 'open'; readonly pages: readonly PdfPage[] }
  | { readonly phase: 'failed'; readonly problem: PreviewProblem };

function usePdf(url: string): PdfState {
  const [state, setState] = useState<PdfState>({ phase: 'loading' });

  useEffect(() => {
    const controller = new AbortController();
    readAttachment(url, MAX_PDF_BYTES, controller.signal)
      .then(async (bytes) => openPdf(bytes, controller.signal))
      .then((pages) => {
        if (!controller.signal.aborted) setState({ phase: 'open', pages });
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        setState({ phase: 'failed', problem: error instanceof AttachmentTooLargeError ? 'tooLarge' : 'unreadable' });
      });
    return () => { controller.abort(); };
  }, [url]);

  return state;
}

interface VisiblePages {
  readonly first: number;
  readonly last: number;
  readonly current: number;
}

function visiblePages(layout: PageLayout, top: number, height: number, requested: number | null): VisiblePages {
  const { boxes } = layout;
  return {
    first: positionAt(boxes, top - height / 2).page,
    last: positionAt(boxes, top + height * 1.5).page,
    current: currentPage(layout, top, height, requested),
  };
}

function PdfPages({ pages, ...stage }: { readonly pages: readonly PdfPage[] } & Omit<StageContext, 'failure'>) {
  const { t } = useTranslation();
  const scrollerRef = useRef<HTMLDivElement>(null);
  const placeRef = useRef<PagePosition>(TOP);
  const requestedRef = useRef<number | null>(null);
  const board = useElementSize(scrollerRef);
  const [chosenScale, setChosenScale] = useState<number | null>(null);
  const [visible, setVisible] = useState<VisiblePages>({ first: 0, last: 0, current: 0 });
  const boardWidth = board?.width ?? 0;
  const boardHeight = board?.height ?? 0;
  const scale = chosenScale ?? fittedPdfScale(pages, boardWidth);
  const layout = useMemo(() => layoutPages(pages, scale), [pages, scale]);

  const readScroll = () => {
    const scroller = scrollerRef.current;
    if (scroller === null) return;
    placeRef.current = positionAt(layout.boxes, scroller.scrollTop + scroller.clientHeight / 2);
    if (!isScrolledToEnd(layout, scroller.scrollTop, scroller.clientHeight)) requestedRef.current = null;
    const next = visiblePages(layout, scroller.scrollTop, scroller.clientHeight, requestedRef.current);
    setVisible((current) => (
      current.first === next.first && current.last === next.last && current.current === next.current ? current : next
    ));
  };

  useLayoutEffect(() => {
    const scroller = scrollerRef.current;
    if (scroller === null || boardHeight === 0) return;
    scroller.scrollTop = offsetOf(layout.boxes, placeRef.current) - boardHeight / 2;
    scroller.scrollLeft = (scroller.scrollWidth - scroller.clientWidth) / 2;
    setVisible(visiblePages(layout, scroller.scrollTop, boardHeight, requestedRef.current));
  }, [boardHeight, layout]);

  useEffect(() => { focusStage(scrollerRef.current); }, []);

  const zoomBy = (factor: number) => { setChosenScale(Math.min(MAX_PDF_SCALE, Math.max(MIN_PDF_SCALE, scale * factor))); };
  const zoomStep = (direction: 1 | -1) => { zoomBy(direction === 1 ? ZOOM_STEP : 1 / ZOOM_STEP); };
  const goTo = (page: number) => {
    const box = layout.boxes[page];
    if (box === undefined) return;
    requestedRef.current = page;
    scrollerRef.current?.scrollTo({ top: box.top - PAGE_GAP });
    readScroll();
  };

  useWheelZoom(scrollerRef, 'pinch', (factor) => { zoomBy(factor); });
  useStageShortcuts(stage.scope, (key) => {
    switch (key) {
      case '+':
      case '=':
        zoomStep(1);
        return true;
      case '-':
        zoomStep(-1);
        return true;
      case '0':
        setChosenScale(null);
        return true;
      case 'ArrowRight':
        goTo(visible.current + 1);
        return true;
      case 'ArrowLeft':
        goTo(visible.current - 1);
        return true;
      default:
        return false;
    }
  });

  return (
    <ViewerStage
      {...stage}
      controls={(
        <>
          <ZoomButtons scale={scale} fitted={chosenScale === null} onZoom={zoomStep} onToggleFit={() => { setChosenScale(chosenScale === null ? 1 : null); }} />
          {pages.length > 1 && (
            <>
              <IconAction icon={ChevronUp} label={t('tickets.previousPage')} disabled={visible.current === 0} onClick={() => { goTo(visible.current - 1); }} />
              <StageLabel>{`${visible.current + 1} / ${pages.length}`}</StageLabel>
              <IconAction icon={ChevronDown} label={t('tickets.nextPage')} disabled={visible.current === pages.length - 1} onClick={() => { goTo(visible.current + 1); }} />
            </>
          )}
        </>
      )}
    >
      <div
        ref={scrollerRef}
        tabIndex={0}
        className="h-full overflow-auto bg-field outline-none"
        onScroll={readScroll}
      >
        <div className="relative min-w-full" style={{ width: layout.width, height: layout.height }}>
          {pages.slice(visible.first, visible.last + 1).map((page, offset) => {
            const index = visible.first + offset;
            const box = layout.boxes[index];
            return box === undefined ? null : <PdfPageView key={index} page={page} number={index + 1} box={box} scale={scale} />;
          })}
        </div>
      </div>
    </ViewerStage>
  );
}

export default function PdfPreview({ file, failure, ...stage }: { readonly file: PreviewableFile } & StageContext) {
  const pdf = usePdf(file.url);
  switch (pdf.phase) {
    case 'open':
      return <PdfPages pages={pdf.pages} {...stage} />;
    case 'loading':
      return <ViewerStage {...stage}><StageSpinner /></ViewerStage>;
    case 'failed':
      return <ViewerStage {...stage}><PreviewFailure {...failure} problem={pdf.problem} /></ViewerStage>;
  }
}
