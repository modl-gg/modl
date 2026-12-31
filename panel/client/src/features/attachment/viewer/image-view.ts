import type { ElementSize } from '@/lib/browser/use-element-size.ts';

export interface ImageView {
  readonly scale: number;
  readonly x: number;
  readonly y: number;
}

export interface Point {
  readonly x: number;
  readonly y: number;
}

const MAX_SCALE = 8;
const MAX_IMAGE_PIXELS = 8192 * 8192;

export const ZOOM_STEP = 1.25;

export function isDrawableImage({ width, height }: ElementSize): boolean {
  return width > 0 && height > 0 && width * height <= MAX_IMAGE_PIXELS;
}

export function fittedView(image: ElementSize, stage: ElementSize): ImageView {
  return { scale: Math.min(1, stage.width / image.width, stage.height / image.height), x: 0, y: 0 };
}

function limited(offset: number, imageLength: number, stageLength: number): number {
  const reach = Math.max(0, (imageLength - stageLength) / 2);
  return Math.min(reach, Math.max(-reach, offset));
}

function withinStage(view: ImageView, image: ElementSize, stage: ElementSize): ImageView {
  return {
    scale: view.scale,
    x: limited(view.x, image.width * view.scale, stage.width),
    y: limited(view.y, image.height * view.scale, stage.height),
  };
}

export function zoomedView(view: ImageView, scale: number, at: Point, image: ElementSize, stage: ElementSize): ImageView {
  const next = Math.min(MAX_SCALE, Math.max(fittedView(image, stage).scale, scale));
  const ratio = next / view.scale;
  return withinStage({ scale: next, x: at.x - (at.x - view.x) * ratio, y: at.y - (at.y - view.y) * ratio }, image, stage);
}

export function shownView(chosen: ImageView | null, image: ElementSize, stage: ElementSize): ImageView {
  const fitted = fittedView(image, stage);
  return chosen === null || chosen.scale <= fitted.scale ? fitted : withinStage(chosen, image, stage);
}

export function pannedView(view: ImageView, by: Point, image: ElementSize, stage: ElementSize): ImageView {
  return withinStage({ scale: view.scale, x: view.x + by.x, y: view.y + by.y }, image, stage);
}
