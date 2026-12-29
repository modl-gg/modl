import { createContext, use, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

const LARGE_TEXT_CLASS = 'large-text';

const LargeTextContext = createContext(false);

export function LargeText({ className, children }: { className?: string; children: ReactNode }) {
  return (
    <LargeTextContext value>
      <div className={cn(LARGE_TEXT_CLASS, className)}>{children}</div>
    </LargeTextContext>
  );
}

export function usePortalTextSize(): string | undefined {
  return use(LargeTextContext) ? LARGE_TEXT_CLASS : undefined;
}
