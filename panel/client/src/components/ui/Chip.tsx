import type { ComponentProps, ReactNode } from 'react';
import { Loader2, X } from 'lucide-react';
import { cn } from '@/lib/utils';

const CHIP_CLASS = 'inline-flex max-w-full items-center font-mono text-xs font-medium text-muted-foreground';
const FOCUS_RING_CLASS = 'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring';

function Bracketed({ children }: { children: ReactNode }) {
  return (
    <>
      <span aria-hidden="true">{'['}</span>
      <span className="inline-flex min-w-0 items-center gap-1">{children}</span>
      <span aria-hidden="true">{']'}</span>
    </>
  );
}

function Chip({ className, children, ...props }: ComponentProps<'span'>) {
  return (
    <span className={cn(CHIP_CLASS, className)} {...props}>
      <Bracketed>{children}</Bracketed>
    </span>
  );
}

function ColorDot({ color, className }: { color: string; className?: string }) {
  return <span className={cn('h-2 w-2 shrink-0 rounded-full', className)} style={{ backgroundColor: color }} aria-hidden="true" />;
}

function ChipButton({ className, children, ...props }: Omit<ComponentProps<'button'>, 'type'>) {
  return (
    <button
      type="button"
      className={cn(CHIP_CLASS, FOCUS_RING_CLASS, 'transition-colors hover:text-foreground disabled:pointer-events-none disabled:opacity-50', className)}
      {...props}
    >
      <Bracketed>{children}</Bracketed>
    </button>
  );
}

function ChipAction({ className, ...props }: Omit<ComponentProps<'button'>, 'type'>) {
  return (
    <button
      type="button"
      className={cn(FOCUS_RING_CLASS, 'inline-flex min-w-0 items-center gap-1 transition-colors hover:text-foreground', className)}
      {...props}
    />
  );
}

interface ChipRemoveButtonProps extends Omit<ComponentProps<'button'>, 'type' | 'aria-label' | 'children'> {
  label: string;
  pending?: boolean;
}

function ChipRemoveButton({ label, pending = false, disabled, className, ...props }: ChipRemoveButtonProps) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled === true || pending}
      className={cn(
        FOCUS_RING_CLASS,
        '-mx-0.5 inline-flex h-4 w-4 shrink-0 items-center justify-center transition-colors hover:text-destructive-text disabled:pointer-events-none disabled:opacity-50',
        className,
      )}
      {...props}
    >
      {pending ? <Loader2 className="h-3 w-3 animate-spin" aria-hidden="true" /> : <X className="h-3 w-3" aria-hidden="true" />}
    </button>
  );
}

export { Chip, ChipAction, ChipButton, ChipRemoveButton, ColorDot };
