import { useRef, useState, type PointerEvent } from 'react';
import { useElementSize, type ElementSize } from '@/lib/browser/use-element-size';
import { cn } from '@/lib/utils';
import type { PreviewableFile } from '../attachment-target';
import { PreviewFailure, type PreviewProblem } from './PreviewFailure';
import { StageSpinner } from './StageSpinner';
import { ViewerStage, type StageContext } from './ViewerStage';
import { ZoomButtons } from './ZoomButtons';
import { fittedView, isDrawableImage, pannedView, shownView, zoomedView, ZOOM_STEP, type ImageView, type Point } from './image-view';
import { useStageShortcuts } from './use-stage-shortcuts';
import { useWheelZoom } from './use-wheel-zoom';

const CENTER: Point = { x: 0, y: 0 };
const DOUBLE_CLICK_ZOOM = 2.5;

interface Grip {
  readonly center: Point;
  readonly spread: number;
}

function gripOf(points: readonly Point[]): Grip {
  const [first = CENTER, second = first] = points;
  return {
    center: { x: (first.x + second.x) / 2, y: (first.y + second.y) / 2 },
    spread: Math.hypot(first.x - second.x, first.y - second.y),
  };
}

export function ImagePreview({ file, failure, ...stage }: { readonly file: PreviewableFile } & StageContext) {
  const boardRef = useRef<HTMLDivElement>(null);
  const pointersRef = useRef(new Map<number, Point>());
  const board = useElementSize(boardRef);
  const [image, setImage] = useState<ElementSize | null>(null);
  const [problem, setProblem] = useState<PreviewProblem | null>(null);
  const [chosen, setChosen] = useState<ImageView | null>(null);

  const ready = image !== null && board !== null && board.width > 0 && board.height > 0;
  const view = ready ? shownView(chosen, image, board) : null;
  const zoomed = ready && view !== null && view.scale > fittedView(image, board).scale;

  const update = (change: (view: ImageView, image: ElementSize, board: ElementSize) => ImageView) => {
    if (image === null || board === null) return;
    setChosen((current) => {
      const next = change(shownView(current, image, board), image, board);
      return next.scale <= fittedView(image, board).scale ? null : next;
    });
  };
  const zoomBy = (factor: number, at: Point) => {
    update((current, picture, area) => zoomedView(current, current.scale * factor, at, picture, area));
  };
  const zoomStep = (direction: 1 | -1) => { zoomBy(direction === 1 ? ZOOM_STEP : 1 / ZOOM_STEP, CENTER); };
  const toggleFit = () => {
    if (zoomed) setChosen(null);
    else update((_, picture, area) => zoomedView(fittedView(picture, area), 1, CENTER, picture, area));
  };

  const pointOf = (event: { readonly clientX: number; readonly clientY: number }): Point => {
    const bounds = boardRef.current?.getBoundingClientRect();
    if (bounds === undefined) return CENTER;
    return { x: event.clientX - bounds.left - bounds.width / 2, y: event.clientY - bounds.top - bounds.height / 2 };
  };

  useWheelZoom(boardRef, 'always', (factor, event) => { zoomBy(factor, pointOf(event)); });

  const movePointer = (event: PointerEvent<HTMLDivElement>) => {
    const pointers = pointersRef.current;
    if (!pointers.has(event.pointerId)) return;
    const before = gripOf([...pointers.values()]);
    pointers.set(event.pointerId, pointOf(event));
    const after = gripOf([...pointers.values()]);
    update((current, picture, area) => {
      const panned = pannedView(current, { x: after.center.x - before.center.x, y: after.center.y - before.center.y }, picture, area);
      return before.spread > 0 && after.spread > 0
        ? zoomedView(panned, panned.scale * (after.spread / before.spread), after.center, picture, area)
        : panned;
    });
  };
  const releasePointer = (event: PointerEvent<HTMLDivElement>) => { pointersRef.current.delete(event.pointerId); };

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
        setChosen(null);
        return true;
      default:
        return false;
    }
  });

  return (
    <ViewerStage
      {...stage}
      arrowsStepFiles
      controls={view !== null && problem === null && (
        <ZoomButtons scale={view.scale} fitted={!zoomed} onZoom={zoomStep} onToggleFit={toggleFit} />
      )}
    >
      {problem === null ? (
        <div
          ref={boardRef}
          className={cn('absolute inset-0 touch-none select-none overflow-hidden', zoomed && 'cursor-grab active:cursor-grabbing')}
          onPointerDown={(event) => {
            if (event.button !== 0) return;
            event.currentTarget.setPointerCapture(event.pointerId);
            pointersRef.current.set(event.pointerId, pointOf(event));
          }}
          onPointerMove={movePointer}
          onPointerUp={releasePointer}
          onPointerCancel={releasePointer}
          onDoubleClick={(event) => {
            if (zoomed) setChosen(null);
            else zoomBy(DOUBLE_CLICK_ZOOM, pointOf(event));
          }}
        >
          {view === null && <StageSpinner />}
          <img
            src={file.url}
            alt={file.name}
            draggable={false}
            className={cn('absolute left-1/2 top-1/2 max-w-none', view === null && 'invisible')}
            style={view === null || image === null ? undefined : {
              width: image.width * view.scale,
              height: image.height * view.scale,
              transform: `translate(-50%, -50%) translate(${view.x}px, ${view.y}px)`,
            }}
            onLoad={(event) => {
              const natural = { width: event.currentTarget.naturalWidth, height: event.currentTarget.naturalHeight };
              if (isDrawableImage(natural)) setImage(natural);
              else setProblem('tooLarge');
            }}
            onError={() => { setProblem('unreadable'); }}
          />
        </div>
      ) : <PreviewFailure {...failure} problem={problem} />}
    </ViewerStage>
  );
}
