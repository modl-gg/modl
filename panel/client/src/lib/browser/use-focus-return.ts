import { useEffect, useRef, type RefObject } from 'react';
import { openerOf, returnFocus, type FocusState } from '@/lib/browser/focus-return';

type AutoFocusHandler = (event: Event) => void;

export interface DialogFocusReturn {
  onOpenAutoFocus: AutoFocusHandler;
  onCloseAutoFocus: AutoFocusHandler;
}

export function documentFocus(): FocusState<HTMLElement> {
  const active = document.activeElement;
  return { active: active instanceof HTMLElement ? active : null, body: document.body };
}

export function useWindowFocus(windowRef: RefObject<HTMLElement | null>): void {
  useEffect(() => {
    const opener = openerOf(documentFocus());
    const shown = windowRef.current;
    if (shown !== null && !shown.contains(document.activeElement)) shown.focus({ preventScroll: true });
    return () => {
      returnFocus(opener, documentFocus(), (active) => shown?.contains(active) === true);
    };
  }, [windowRef]);
}

export function useDialogFocusReturn(onOpenAutoFocus: AutoFocusHandler | undefined, onCloseAutoFocus: AutoFocusHandler | undefined): DialogFocusReturn {
  const openerRef = useRef<HTMLElement | null>(null);
  return {
    onOpenAutoFocus: (event) => {
      openerRef.current = openerOf(documentFocus());
      onOpenAutoFocus?.(event);
    },
    onCloseAutoFocus: (event) => {
      const opener = openerRef.current;
      openerRef.current = null;
      onCloseAutoFocus?.(event);
      if (!event.defaultPrevented && returnFocus(opener, documentFocus(), () => false)) event.preventDefault();
    },
  };
}
