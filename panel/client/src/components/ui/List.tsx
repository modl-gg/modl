import type { ReactNode, Ref } from 'react';
import { Link } from 'wouter';
import type { SortHandle } from '@/lib/sorting/use-sortable';
import { cn } from '@/lib/utils';
import { SortGrip } from './SortGrip';

const COLUMN_CLASSES = 'shrink-0 sm:w-[52%]';
const GUTTER_GRIP_CLASSES = 'relative z-10 pointer-fine:lg:absolute pointer-fine:lg:-left-7 pointer-fine:lg:opacity-0 pointer-fine:lg:transition-opacity pointer-fine:lg:focus-visible:opacity-100';

interface ListGroupProps {
  ref?: Ref<HTMLElement>;
  title: string;
  count?: number;
  column?: string | undefined;
  meta?: ReactNode;
  description?: string | undefined;
  actions?: ReactNode;
  handle?: SortHandle | undefined;
  dragging?: boolean;
  children: ReactNode;
}

export function ListGroup({ ref, title, count, column, meta, description, actions, handle, dragging = false, children }: ListGroupProps) {
  return (
    <section ref={ref} className={cn(dragging && 'opacity-50')}>
      <div className="group/heading relative flex min-h-9 items-center gap-3 border-b pb-2">
        {handle !== undefined && <SortGrip handle={handle} className={cn(GUTTER_GRIP_CLASSES, 'group-hover/heading:opacity-100')} />}
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-2">
            <h3 className="min-w-0 break-words text-label font-semibold">{count === undefined ? title : `${title} – ${count}`}</h3>
            {meta}
          </div>
          {description !== undefined && description !== '' && <p className="text-label text-muted-foreground">{description}</p>}
        </div>
        {column !== undefined && <span className={cn(COLUMN_CLASSES, 'hidden text-label font-semibold sm:block')}>{column}</span>}
        {actions}
      </div>
      {children}
    </section>
  );
}

export function ListRows({ ref, children }: { ref?: Ref<HTMLDivElement>; children: ReactNode }) {
  return <div ref={ref} className="divide-y">{children}</div>;
}

interface ListRowProps {
  ref?: Ref<HTMLDivElement>;
  number?: number;
  title: ReactNode;
  description?: string | undefined;
  href?: string | undefined;
  column: ReactNode;
  actions?: ReactNode;
  handle?: SortHandle | undefined;
  dragging?: boolean;
}

export function ListRow({ ref, number, title, description, href, column, actions, handle, dragging = false }: ListRowProps) {
  return (
    <div
      ref={ref}
      className={cn(
        'group/row relative isolate flex min-h-13 items-center gap-3 py-2',
        (href !== undefined || handle !== undefined) && 'before:absolute before:-inset-x-3 before:-inset-y-px before:-z-10 before:rounded-lg hover:before:bg-row-hover',
        dragging && 'opacity-50',
      )}
    >
      {handle !== undefined && <SortGrip handle={handle} className={cn(GUTTER_GRIP_CLASSES, 'group-hover/row:opacity-100')} />}
      {number !== undefined && <span className="w-6 shrink-0 text-right font-mono text-label text-muted-foreground">{number}</span>}
      <div className="min-w-0 flex-1 break-words">
        <div className="text-sm font-medium">
          {href === undefined ? title : (
            <Link href={href} className="after:absolute after:-inset-x-3 after:inset-y-0 after:rounded-lg focus-visible:outline-hidden focus-visible:after:ring-2 focus-visible:after:ring-ring">
              {title}
            </Link>
          )}
        </div>
        {description !== undefined && description !== '' && <p className="text-label text-muted-foreground">{description}</p>}
      </div>
      <div className={cn(COLUMN_CLASSES, 'flex items-center justify-between gap-3')}>
        <div className="flex min-w-0 flex-wrap gap-x-2 text-label text-muted-foreground max-sm:justify-end">{column}</div>
        <div className="relative z-10 flex shrink-0 gap-2 empty:hidden">{actions}</div>
      </div>
    </div>
  );
}
