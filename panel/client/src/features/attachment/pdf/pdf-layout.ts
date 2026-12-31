import type { ElementSize } from '@/lib/browser/use-element-size.ts';

export interface PageSize extends ElementSize {
  readonly shrink: number;
}

export interface PageBox extends ElementSize {
  readonly top: number;
}

export interface PageLayout extends ElementSize {
  readonly boxes: readonly PageBox[];
}

export interface PagePosition {
  readonly page: number;
  readonly fraction: number;
}

export const PAGE_GAP = 12;
export const MIN_PDF_SCALE = 0.1;
export const MAX_PDF_SCALE = 4;
const MAX_PAGE_LENGTH = 20_000;
const MAX_CANVAS_PIXELS = 4096 * 4096;
const MAX_CANVAS_SIDE = 8192;

export function shownPageSize({ width, height }: ElementSize): PageSize {
  const shrink = Math.min(1, MAX_PAGE_LENGTH / Math.max(width, height));
  return { width: Math.max(1, width * shrink), height: Math.max(1, height * shrink), shrink };
}

export function layoutPages(sizes: readonly ElementSize[], scale: number): PageLayout {
  const boxes: PageBox[] = [];
  let top = PAGE_GAP;
  let width = 0;
  for (const size of sizes) {
    const box = { top, width: size.width * scale, height: size.height * scale };
    boxes.push(box);
    top += box.height + PAGE_GAP;
    width = Math.max(width, box.width);
  }
  return { boxes, width: width + PAGE_GAP * 2, height: top };
}

export function fittedPdfScale(sizes: readonly ElementSize[], stageWidth: number): number {
  const widest = Math.max(1, ...sizes.map((size) => size.width));
  return Math.min(1, Math.max(MIN_PDF_SCALE, (stageWidth - PAGE_GAP * 2) / widest));
}

export function positionAt(boxes: readonly PageBox[], y: number): PagePosition {
  const found = boxes.findLastIndex((box) => box.top <= y);
  const page = Math.max(0, found);
  const box = boxes[page];
  return { page, fraction: box === undefined ? 0 : Math.min(1, Math.max(0, (y - box.top) / box.height)) };
}

export function offsetOf(boxes: readonly PageBox[], { page, fraction }: PagePosition): number {
  const box = boxes[page];
  return box === undefined ? 0 : box.top + box.height * fraction;
}

export function isScrolledToEnd(layout: PageLayout, top: number, height: number): boolean {
  return top >= layout.height - height - 1;
}

export function currentPage(layout: PageLayout, top: number, height: number, requested: number | null): number {
  const { boxes } = layout;
  if (!isScrolledToEnd(layout, top, height)) return Math.max(0, boxes.findIndex((box) => box.top + box.height / 2 > top));
  const target = requested === null ? undefined : boxes[requested];
  if (requested !== null && target !== undefined && isScrolledToEnd(layout, target.top - PAGE_GAP, height)) return requested;
  return layout.height <= height ? 0 : boxes.length - 1;
}

export function canvasScale({ width, height }: ElementSize, pixelRatio: number): number {
  return Math.min(pixelRatio, Math.sqrt(MAX_CANVAS_PIXELS / (width * height)), MAX_CANVAS_SIDE / width, MAX_CANVAS_SIDE / height);
}
