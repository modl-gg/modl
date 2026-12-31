export type SlideDirection = 'forward' | 'back';
export type PageDepth = (path: string) => number | null;

export function depthUnder(root: string): PageDepth {
  return (path) => {
    if (path === root) return 0;
    if (!path.startsWith(`${root}/`)) return null;
    return path.slice(root.length + 1).split('/').filter((segment) => segment !== '').length;
  };
}

export function slideDirection(from: number | null, to: number | null): SlideDirection | null {
  if (from === null || to === null || from === to) return null;
  return to > from ? 'forward' : 'back';
}
