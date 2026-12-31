import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

export function profileRecordClasses(opens: boolean): string {
  return cn('rounded-md px-2 py-3', opens && 'cursor-pointer hover:bg-muted/50');
}

interface ProfileRecordProps {
  readonly heading: ReactNode;
  readonly control?: ReactNode;
  readonly facts: readonly string[];
  readonly children?: ReactNode;
}

export function ProfileRecord({ heading, control, facts, children }: ProfileRecordProps) {
  return (
    <>
      <div className="flex items-start justify-between gap-2">
        <div className="flex min-w-0 flex-1 flex-wrap items-center gap-1.5">{heading}</div>
        {control}
      </div>
      {children}
      <p className="mt-1 text-xs text-muted-foreground wrap-anywhere">{facts.filter((fact) => fact !== '').join(' · ')}</p>
    </>
  );
}

export function ProfileRecordTitle({ children }: { readonly children: ReactNode }) {
  return <span className="text-sm font-medium wrap-anywhere">{children}</span>;
}
