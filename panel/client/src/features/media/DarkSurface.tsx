import type { ReactNode } from 'react';
import { LoadingSpinner } from '@/components/ui/LoadingSpinner';

export function DarkSurface({ children }: { readonly children: ReactNode }) {
  return <div className="flex h-full w-full flex-col items-center justify-center gap-3 bg-black px-6 text-center text-sm text-white/80">{children}</div>;
}

export function DarkSpinner() {
  return (
    <DarkSurface>
      <LoadingSpinner className="h-6 w-6 text-white/70" />
    </DarkSurface>
  );
}
