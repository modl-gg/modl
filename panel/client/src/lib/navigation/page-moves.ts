export type SlideDirection = 'forward' | 'back';

export type PageMoveRule = (from: string, to: string) => SlideDirection | null;

export function directionBetween(from: number | null, to: number | null): SlideDirection | null {
  if (from === null || to === null || from === to) return null;
  return to > from ? 'forward' : 'back';
}

export function movesUnder(root: string): PageMoveRule {
  const depthOf = (path: string) => {
    if (path === root) return 0;
    if (!path.startsWith(`${root}/`)) return null;
    return path.slice(root.length + 1).split('/').filter((segment) => segment !== '').length;
  };
  return (from, to) => directionBetween(depthOf(from), depthOf(to));
}
