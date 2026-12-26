import { useSyncExternalStore, type ReactNode } from 'react';
import type { ToastProps } from '@/components/ui/toast';

const TOAST_LIMIT = 3;
const TOAST_REMOVE_DELAY_MS = 5_000;

interface ToastContent {
  readonly title?: ReactNode;
  readonly description?: ReactNode;
  readonly variant?: ToastProps['variant'];
}

interface ShownToast extends ToastContent {
  readonly id: string;
  readonly open: boolean;
  readonly onOpenChange: (open: boolean) => void;
}

type Action =
  | { readonly type: 'ADD'; readonly toast: ShownToast }
  | { readonly type: 'DISMISS'; readonly id: string }
  | { readonly type: 'REMOVE'; readonly id: string };

const listeners = new Set<() => void>();
let shownToasts: readonly ShownToast[] = [];
let lastId = 0;

function reduce(toasts: readonly ShownToast[], action: Action): readonly ShownToast[] {
  switch (action.type) {
    case 'ADD':
      return [action.toast, ...toasts].slice(0, TOAST_LIMIT);
    case 'DISMISS':
      return toasts.map((shown) => (shown.id === action.id ? { ...shown, open: false } : shown));
    case 'REMOVE':
      return toasts.filter((shown) => shown.id !== action.id);
  }
}

function dispatch(action: Action): void {
  shownToasts = reduce(shownToasts, action);
  listeners.forEach((listener) => { listener(); });
}

function dismiss(id: string): void {
  dispatch({ type: 'DISMISS', id });
  setTimeout(() => { dispatch({ type: 'REMOVE', id }); }, TOAST_REMOVE_DELAY_MS);
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function readToasts(): readonly ShownToast[] {
  return shownToasts;
}

export function toast(content: ToastContent): void {
  lastId += 1;
  const id = String(lastId);
  dispatch({
    type: 'ADD',
    toast: {
      ...content,
      id,
      open: true,
      onOpenChange: (open) => {
        if (!open) dismiss(id);
      },
    },
  });
}

export function useToasts(): readonly ShownToast[] {
  return useSyncExternalStore(subscribe, readToasts, readToasts);
}
