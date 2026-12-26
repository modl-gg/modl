export interface NavigationBlock {
  path: string;
  state?: unknown;
  onBlocked: () => void;
  searchParams?: readonly string[];
}

export interface RestoredLocation {
  readonly path: string;
  readonly state: unknown;
}

export interface NavigationGuard {
  activate: (block: NavigationBlock) => () => void;
  intercept: (target: string, currentHref: string) => boolean;
  restoreTarget: (currentHref: string) => RestoredLocation | null;
}

export function pathOf(target: string, currentHref: string): string {
  return new URL(target, currentHref).pathname;
}

function leaves(block: NavigationBlock, from: string, to: string, base: string): boolean {
  if (pathOf(from, base) !== pathOf(to, base)) return true;
  const before = new URL(from, base).searchParams;
  const after = new URL(to, base).searchParams;
  return (block.searchParams ?? []).some((param) => before.get(param) !== after.get(param));
}

export function createNavigationGuard(): NavigationGuard {
  const blocks: NavigationBlock[] = [];
  const current = (): NavigationBlock | undefined => blocks.at(-1);

  return {
    activate: (block) => {
      blocks.push(block);
      return () => {
        const index = blocks.indexOf(block);
        if (index !== -1) blocks.splice(index, 1);
      };
    },
    intercept: (target, currentHref) => {
      const block = current();
      if (block === undefined || !leaves(block, currentHref, target, currentHref)) return false;
      block.onBlocked();
      return true;
    },
    restoreTarget: (currentHref) => {
      const block = current();
      if (block === undefined || !leaves(block, block.path, currentHref, currentHref)) return null;
      block.onBlocked();
      return { path: block.path, state: block.state ?? null };
    },
  };
}

export const navigationGuard = createNavigationGuard();
