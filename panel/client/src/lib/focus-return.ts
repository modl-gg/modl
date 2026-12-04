export interface FocusTarget {
  readonly isConnected: boolean;
  readonly focus: (options?: FocusOptions) => void;
}

export interface FocusState<T extends FocusTarget> {
  readonly active: T | null;
  readonly body: T | null;
}

export function openerOf<T extends FocusTarget>({ active, body }: FocusState<T>): T | null {
  return active === body ? null : active;
}

export function returnFocus<T extends FocusTarget>(opener: T | null, { active, body }: FocusState<T>, isLeaving: (element: T) => boolean): boolean {
  if (!opener?.isConnected) return false;
  if (active !== null && active !== body && !isLeaving(active)) return false;
  opener.focus({ preventScroll: true });
  return true;
}
