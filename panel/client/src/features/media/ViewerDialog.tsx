import type { ReactNode, RefObject } from 'react';
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/Dialog';

export function ViewerHeading({ title, details }: { readonly title: string; readonly details: readonly string[] }) {
  return (
    <div className="flex min-w-0 items-baseline gap-3">
      <DialogTitle className="truncate text-base leading-normal">{title}</DialogTitle>
      {details.length > 0 && <p className="hidden truncate text-xs text-muted-foreground sm:block">{details.join(' · ')}</p>}
    </div>
  );
}

function suppressWhileCaptured(event: KeyboardEvent): void {
  if (document.fullscreenElement instanceof Element || document.pointerLockElement instanceof Element) event.preventDefault();
}

interface ViewerDialogProps {
  readonly contentRef: RefObject<HTMLDivElement | null>;
  readonly heading: ReactNode;
  readonly actions: ReactNode;
  readonly children: ReactNode;
  readonly onClose: () => void;
}

export function ViewerDialog({ contentRef, heading, actions, children, onClose }: ViewerDialogProps) {
  return (
    <Dialog open onOpenChange={(next) => { if (!next) onClose(); }}>
      <DialogContent
        ref={contentRef}
        aria-describedby={undefined}
        className="flex h-dvh max-h-dvh w-screen max-w-none flex-col gap-0 overflow-hidden rounded-none border-0 p-0 sm:h-[88vh] sm:w-[90vw] sm:rounded-lg sm:border"
        onOpenAutoFocus={(event) => {
          event.preventDefault();
          contentRef.current?.focus({ preventScroll: true });
        }}
        onEscapeKeyDown={suppressWhileCaptured}
      >
        <header className="flex h-12 shrink-0 items-center justify-between gap-3 border-b pl-4 pr-12">
          {heading}
          <div className="flex shrink-0 items-center gap-1">{actions}</div>
        </header>
        <div className="min-h-0 flex-1">{children}</div>
      </DialogContent>
    </Dialog>
  );
}
