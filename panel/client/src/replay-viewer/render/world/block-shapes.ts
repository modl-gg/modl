export function isPaneLike(name: string): boolean {
  return name.endsWith('_pane') || name.endsWith('_bars');
}
