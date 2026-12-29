import type { ReactNode, Ref } from 'react';
import type { SortHandle } from '@/lib/sorting/use-sortable';
import { cn } from '@/lib/utils';
import { SortGrip } from './SortGrip';

function hasContent(node: ReactNode): boolean {
  if (Array.isArray(node)) return node.length > 0;
  return node !== undefined && node !== null && node !== false && node !== '';
}

function Actions({ children }: { children: ReactNode }) {
  if (!hasContent(children)) return null;
  return <div className="flex shrink-0 items-center gap-1">{children}</div>;
}

interface GroupCardProps {
  ref?: Ref<HTMLDivElement>;
  title: ReactNode;
  meta?: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  handle?: SortHandle | undefined;
  dragging?: boolean;
  children?: ReactNode;
}

export function GroupCard({ ref, title, meta, description, actions, handle, dragging = false, children }: GroupCardProps) {
  return (
    <div ref={ref} className={cn('space-y-3 rounded-lg border p-3', dragging && 'opacity-50')}>
      <div className="flex items-center gap-3">
        {handle !== undefined && <SortGrip handle={handle} />}
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
            <h3 className="min-w-0 truncate text-sm font-semibold">{title}</h3>
            {meta}
          </div>
          {hasContent(description) && <p className="text-sm text-muted-foreground">{description}</p>}
        </div>
        <Actions>{actions}</Actions>
      </div>
      {children}
    </div>
  );
}

export function GroupRows({ ref, children }: { ref?: Ref<HTMLDivElement>; children: ReactNode }) {
  return <div ref={ref} className="space-y-2">{children}</div>;
}

interface GroupRowProps {
  ref?: Ref<HTMLDivElement>;
  title: ReactNode;
  meta?: ReactNode;
  description?: ReactNode;
  detail?: ReactNode;
  leading?: ReactNode;
  actions?: ReactNode;
  handle?: SortHandle | undefined;
  dragging?: boolean;
}

export function GroupRow({ ref, title, meta, description, detail, leading, actions, handle, dragging = false }: GroupRowProps) {
  return (
    <div ref={ref} className={cn('flex items-center gap-3 rounded-md border bg-background px-3 py-2', dragging && 'opacity-50')}>
      {handle !== undefined && <SortGrip handle={handle} />}
      {leading}
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className="min-w-0 truncate text-sm font-medium">{title}</span>
          {meta}
        </div>
        {hasContent(description) && <p className="line-clamp-2 text-sm text-muted-foreground">{description}</p>}
        {hasContent(detail) && <p className="text-xs text-muted-foreground">{detail}</p>}
      </div>
      <Actions>{actions}</Actions>
    </div>
  );
}
