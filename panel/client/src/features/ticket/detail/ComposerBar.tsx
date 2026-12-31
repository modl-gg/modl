import type { ReactNode } from 'react';

export function ComposerBar({ children }: { children: ReactNode }) {
  return (
    <div className="max-h-[75%] shrink-0 overflow-y-auto px-3 pt-1 pb-[calc(0.75rem+env(safe-area-inset-bottom))] lg:px-5 lg:pb-5">{children}</div>
  );
}
