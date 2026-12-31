import type { ReactNode, Ref } from 'react';
import { Link } from 'wouter';
import type { SortActivity, SortHandle } from '@/lib/sorting/use-sortable';
import { cn } from '@/lib/utils';
import { SortGrip } from './SortGrip';

const COLUMN_CLASSES = 'shrink-0 max-sm:max-w-[60%] sm:w-[52%]';
const GUTTER_GRIP_CLASSES = 'relative z-10 pointer-fine:lg:absolute pointer-fine:lg:-left-7';
const HIDDEN_GRIP_CLASSES = 'pointer-fine:lg:opacity-0 pointer-fine:lg:transition-opacity pointer-fine:lg:focus-visible:opacity-100';

function gripClasses(activity: SortActivity, revealed: string): string {
  return cn(GUTTER_GRIP_CLASSES, activity !== 'dragged' && HIDDEN_GRIP_CLASSES, activity === 'idle' && revealed);
}

interface ListGroupProps {
  ref?: Ref<HTMLElement>;
  title: string;
  count?: number | undefined;
  column?: ReactNode;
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
        {handle !== undefined && <SortGrip handle={handle} className={gripClasses(handle.activity, 'group-hover/heading:opacity-100')} />}
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-2">
            <h3 className="min-w-0 break-words text-label font-semibold">{count === undefined ? title : `${title} – ${count}`}</h3>
            {meta}
          </div>
          {description !== undefined && description !== '' && <p className="text-label text-muted-foreground">{description}</p>}
        </div>
        {column === undefined ? actions : (
          <div className={cn(COLUMN_CLASSES, 'flex items-center justify-end gap-3 sm:justify-between')}>
            <div className="hidden min-w-0 text-label font-semibold sm:block">{column}</div>
            {actions}
          </div>
        )}
      </div>
      {children}
    </section>
  );
}

export function ListRows({ ref, children }: { ref?: Ref<HTMLDivElement>; children: ReactNode }) {
  return <div ref={ref} role="list" className="divide-y">{children}</div>;
}

export function ListColumns({ className, children }: { className?: string | undefined; children: ReactNode }) {
  return <div className={cn('flex min-w-0 gap-3 *:min-w-0 max-sm:flex-col max-sm:gap-0 max-sm:text-right *:first:shrink-0 sm:*:w-28 xl:*:w-40', className)}>{children}</div>;
}

interface ListRowProps {
  ref?: Ref<HTMLDivElement>;
  number?: number;
  title: ReactNode;
  description?: ReactNode;
  href?: string | undefined;
  onOpen?: (() => void) | undefined;
  column?: ReactNode;
  actions?: ReactNode;
  handle?: SortHandle | undefined;
  dragging?: boolean;
}

const OPENS_ROW_CLASSES = 'after:absolute after:-inset-x-3 after:inset-y-0 after:rounded-lg focus-visible:outline-hidden focus-visible:after:ring-2 focus-visible:after:ring-ring';

function RowTitle({ title, href, onOpen }: Pick<ListRowProps, 'title' | 'href' | 'onOpen'>) {
  if (href !== undefined) return <Link href={href} className={OPENS_ROW_CLASSES}>{title}</Link>;
  if (onOpen !== undefined) return <button type="button" className={cn('max-w-full text-left', OPENS_ROW_CLASSES)} onClick={onOpen}>{title}</button>;
  return <>{title}</>;
}

export function ListRow({ ref, number, title, description, href, onOpen, column, actions, handle, dragging = false }: ListRowProps) {
  const interactive = href !== undefined || onOpen !== undefined || handle !== undefined;
  const activity = handle?.activity ?? 'idle';
  return (
    <div
      ref={ref}
      role="listitem"
      className={cn(
        'group/row relative isolate flex min-h-13 items-center gap-3 py-2',
        interactive && 'before:absolute before:-inset-x-3 before:-inset-y-px before:-z-10 before:rounded-lg',
        interactive && activity === 'idle' && 'hover:before:bg-row-hover',
        activity === 'dragged' && 'before:bg-muted',
        dragging && 'opacity-50',
      )}
    >
      {handle !== undefined && <SortGrip handle={handle} className={gripClasses(handle.activity, 'group-hover/row:opacity-100')} />}
      {number !== undefined && <span className="w-6 shrink-0 text-right font-mono text-label text-muted-foreground">{number}</span>}
      <div className="min-w-0 flex-1 wrap-anywhere">
        <div className="text-sm font-medium"><RowTitle title={title} href={href} onOpen={onOpen} /></div>
        {description !== undefined && description !== '' && <p className={cn('max-w-2xl text-label text-muted-foreground', typeof description === 'string' && 'line-clamp-2')}>{description}</p>}
      </div>
      <div className={cn('flex items-center justify-between gap-3', column === undefined ? 'shrink-0' : COLUMN_CLASSES)}>
        {column !== undefined && <div className="flex min-w-0 flex-wrap gap-x-2 wrap-anywhere text-label text-muted-foreground max-sm:justify-end">{column}</div>}
        <div className="relative z-10 flex shrink-0 gap-2 empty:hidden">{actions}</div>
      </div>
    </div>
  );
}
