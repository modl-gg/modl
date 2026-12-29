import type { ComponentProps } from 'react';
import { Loader2, X } from 'lucide-react';
import { cn } from '@/lib/utils';

const CHIP_CLASS = 'inline-flex max-w-full items-center gap-1 text-xs text-muted-foreground';
const FOCUS_RING_CLASS = 'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring';

function Bracket({ mark }: { mark: '[' | ']' }) {
  return <span className="shrink-0 font-mono text-muted-foreground/60" aria-hidden="true">{mark}</span>;
}

function Chip({ className, children, ...props }: ComponentProps<'span'>) {
  return (
    <span className={cn(CHIP_CLASS, className)} {...props}>
      <Bracket mark="[" />
      {children}
      <Bracket mark="]" />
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
      <Bracket mark="[" />
      {children}
      <Bracket mark="]" />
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
        'inline-flex h-4 w-4 shrink-0 items-center justify-center transition-colors hover:text-destructive-text disabled:pointer-events-none disabled:opacity-50',
        className,
      )}
      {...props}
    >
      {pending ? <Loader2 className="h-3 w-3 animate-spin" aria-hidden="true" /> : <X className="h-3 w-3" aria-hidden="true" />}
    </button>
  );
}

export { Chip, ChipAction, ChipButton, ChipRemoveButton, ColorDot };
