import type { NavigationKind } from '@/lib/navigation/guarded-location';
import type { SlideDirection } from '@/lib/navigation/page-moves';
import { pagePlaceOf } from './app-pages.ts';

const LONGEST_TRAIL = 64;
const OPPOSITE = { forward: 'back', back: 'forward' } as const satisfies Record<SlideDirection, SlideDirection>;

interface TrailEntry {
  readonly path: string;
  readonly enteredBy: SlideDirection | null;
}

export interface PageTrail {
  readonly entries: readonly TrailEntry[];
  readonly position: number;
  readonly path: string;
  readonly from: string | null;
  readonly direction: SlideDirection | null;
}

export function startTrail(path: string): PageTrail {
  return { entries: [{ path, enteredBy: null }], position: 0, path, from: null, direction: null };
}

function directionOfClick(from: string, to: string): SlideDirection | null {
  const source = pagePlaceOf(from);
  const target = pagePlaceOf(to);
  if (source === null || source.area !== target?.area) return null;
  if (target.level === 'record') return 'forward';
  if (target.level === 'home') return 'back';
  if (source.level === 'home') return 'forward';
  return source.listPage === to ? 'back' : null;
}

function enter(trail: PageTrail, to: string, kept: readonly TrailEntry[]): PageTrail {
  const direction = directionOfClick(trail.path, to);
  const entries = [...kept, { path: to, enteredBy: direction }].slice(-LONGEST_TRAIL);
  return { entries, position: entries.length - 1, path: to, from: trail.path, direction };
}

function stepThroughHistory(trail: PageTrail, to: string): PageTrail {
  const { entries, position, path: from } = trail;
  const left = entries[position]?.enteredBy ?? null;
  if (entries[position - 1]?.path === to) {
    return { entries, position: position - 1, path: to, from, direction: left === null ? null : OPPOSITE[left] };
  }
  const next = entries[position + 1];
  if (next?.path === to) return { entries, position: position + 1, path: to, from, direction: next.enteredBy };
  const seen = entries.findLastIndex((entry) => entry.path === to);
  if (seen === -1) return enter(trail, to, []);
  return { entries, position: seen, path: to, from, direction: directionOfClick(from, to) };
}

export function followTrail(trail: PageTrail, to: string, kind: NavigationKind): PageTrail {
  switch (kind) {
    case 'push':
      return enter(trail, to, trail.entries.slice(0, trail.position + 1));
    case 'replace':
      return enter(trail, to, trail.entries.slice(0, trail.position));
    case 'history':
      return stepThroughHistory(trail, to);
  }
}
