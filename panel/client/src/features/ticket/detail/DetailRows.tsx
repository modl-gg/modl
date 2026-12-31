import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

export function DetailRows({ className, children }: { className?: string; children: ReactNode }) {
  return <dl className={cn('grid gap-x-10 gap-y-3 text-sm', className)}>{children}</dl>;
}

export function DetailRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex items-baseline justify-between gap-4">
      <dt className="shrink-0 text-muted-foreground">{label}</dt>
      <dd className="min-w-0 text-right wrap-anywhere">{children}</dd>
    </div>
  );
}
