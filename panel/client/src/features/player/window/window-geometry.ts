export interface Size {
  readonly width: number;
  readonly height: number;
}

export interface Point {
  readonly x: number;
  readonly y: number;
}

export type Edge = -1 | 0 | 1;

export interface Geometry {
  readonly size: Size;
  readonly position: Point;
}

export interface Span {
  readonly start: number;
  readonly length: number;
}

const STAGGER_OFFSET_PX = 20;

export function clampToViewport(position: Point, size: Size, viewport: Size): Point {
  return {
    x: Math.max(0, Math.min(position.x, viewport.width - size.width)),
    y: Math.max(0, Math.min(position.y, viewport.height - size.height)),
  };
}

export function fittedToViewport(geometry: Geometry, minSize: Size, viewport: Size): Geometry {
  const size = {
    width: Math.max(minSize.width, Math.min(geometry.size.width, viewport.width)),
    height: Math.max(minSize.height, Math.min(geometry.size.height, viewport.height)),
  };
  return { size, position: clampToViewport(geometry.position, size, viewport) };
}

export function staggeredGeometry(preferred: Geometry, stagger: number, minSize: Size, viewport: Size): Geometry {
  const offset = stagger * STAGGER_OFFSET_PX;
  const position = { x: preferred.position.x + offset, y: preferred.position.y + offset };
  return fittedToViewport({ size: preferred.size, position }, minSize, viewport);
}

export function resizedAlong(edge: Edge, { start, length }: Span, delta: number, minLength: number, viewportLength: number): Span {
  if (edge === 0) return { start, length };
  const maxLength = edge === -1 ? start + length : viewportLength - start;
  const resized = Math.min(Math.max(minLength, length + edge * delta), Math.max(minLength, maxLength));
  return { start: edge === -1 ? start + length - resized : start, length: resized };
}
