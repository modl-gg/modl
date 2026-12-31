import { useId, type ReactNode } from 'react';
import { cn } from '@/lib/utils';
import { Label } from '@/components/ui/Label';
import { isRenderable } from '@/components/ui/renderable';

export interface FieldControlProps {
  id: string;
  'aria-describedby': string | undefined;
  'aria-invalid': boolean;
}

const LAYOUT_CLASSES = {
  stacked: 'space-y-2',
  row: 'grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1 *:[label]:text-sm *:[label]:leading-snug *:[p]:col-span-2 *:[p]:text-right',
  wide: 'max-sm:space-y-2 sm:grid sm:grid-cols-[minmax(0,1fr)_minmax(0,24rem)] sm:items-center sm:gap-x-4 sm:gap-y-1 *:[label]:text-sm *:[label]:leading-snug sm:*:[p]:col-start-2',
} as const;

export type FieldLayout = keyof typeof LAYOUT_CLASSES;

interface FieldProps {
  label: ReactNode;
  hint?: ReactNode;
  error?: ReactNode;
  managed?: ReactNode;
  layout?: FieldLayout;
  className?: string;
  children: (control: FieldControlProps) => ReactNode;
}

export function Field({ label, hint, error, managed, layout = 'stacked', className, children }: FieldProps) {
  const id = useId();
  const messageId = `${id}-message`;
  const managedId = `${id}-managed`;
  const invalid = isRenderable(error);
  const message = invalid ? error : hint;
  const hasMessage = isRenderable(message);
  const hasManaged = isRenderable(managed);
  const describedBy = [hasMessage ? messageId : null, hasManaged ? managedId : null].filter((entry) => entry !== null).join(' ');

  return (
    <div className={cn(LAYOUT_CLASSES[layout], className)}>
      <Label htmlFor={id}>{label}</Label>
      {children({ id, 'aria-describedby': describedBy === '' ? undefined : describedBy, 'aria-invalid': invalid })}
      {hasMessage && (
        <p id={messageId} className={invalid ? 'text-sm font-medium text-destructive-text' : 'text-xs text-muted-foreground'}>{message}</p>
      )}
      {hasManaged && <p id={managedId} className="text-xs text-muted-foreground">{managed}</p>}
    </div>
  );
}

interface FieldGroupProps {
  label: string;
  children: ReactNode;
}

export function FieldGroup({ label, children }: FieldGroupProps) {
  const labelId = useId();
  return (
    <div role="group" aria-labelledby={labelId} className={LAYOUT_CLASSES.wide}>
      <span id={labelId} className="block text-sm font-medium leading-snug">{label}</span>
      {children}
    </div>
  );
}
