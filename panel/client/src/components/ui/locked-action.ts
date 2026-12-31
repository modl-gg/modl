import type { ComponentProps } from 'react';
import type { Button } from '@/components/ui/Button';
import { toast } from '@/components/ui/use-toast';

export const LOCKED_CLASSES = 'cursor-default text-muted-foreground/50 hover:text-muted-foreground/50';

export function lockedProps(reason: string): Pick<ComponentProps<typeof Button>, 'type' | 'aria-disabled' | 'onClick' | 'onPointerDown' | 'onKeyDown'> {
  return {
    'type': 'button',
    'aria-disabled': true,
    'onClick': (event) => {
      event.preventDefault();
      toast({ title: reason });
    },
    'onPointerDown': undefined,
    'onKeyDown': undefined,
  };
}
