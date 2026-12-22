export function angleDelta(from: number, to: number): number {
  const delta = ((to - from) % 360 + 540) % 360 - 180;
  return Number.isFinite(delta) ? delta : 0;
}
