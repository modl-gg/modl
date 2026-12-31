import { useId, type ComponentProps, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

interface SectionProps extends Omit<ComponentProps<'section'>, 'title' | 'aria-labelledby'> {
  title?: string | undefined;
  hint?: string | undefined;
  action?: ReactNode;
}

export function Section({ title, hint, action, className, children, ...props }: SectionProps) {
  const titleId = useId();
  return (
    <section className={cn('space-y-5', className)} aria-labelledby={title === undefined ? undefined : titleId} {...props}>
      {title !== undefined && (
        <div className="flex items-center justify-between gap-4">
          <h3 id={titleId} className="text-label font-semibold">{title}</h3>
          {action}
        </div>
      )}
      {hint !== undefined && <p className="text-label text-muted-foreground">{hint}</p>}
      {children}
    </section>
  );
}
