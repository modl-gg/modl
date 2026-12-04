export function pageWindow(current: number, total: number, size = 5): number[] {
  const length = Math.max(0, Math.min(size, total));
  const start = Math.max(1, Math.min(current - Math.floor(size / 2), total - size + 1));
  return Array.from({ length }, (_, index) => start + index);
}
