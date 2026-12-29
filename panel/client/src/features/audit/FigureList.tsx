import type { ReactNode } from 'react';

export function FigureList({ children }: { children: ReactNode }) {
  return <dl className="flex flex-wrap gap-x-8 gap-y-2 text-sm">{children}</dl>;
}

interface FigureProps {
  label: string;
  value: ReactNode;
  detail?: ReactNode;
}

export function Figure({ label, value, detail }: FigureProps) {
  return (
    <div className="flex min-w-0 items-baseline gap-2">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="flex items-baseline gap-2">
        <span className="font-medium tabular-nums text-foreground">{value}</span>
        {detail !== undefined && <span className="text-xs text-muted-foreground">{detail}</span>}
      </dd>
    </div>
  );
}
