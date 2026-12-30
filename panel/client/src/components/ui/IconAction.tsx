import type { ComponentProps } from 'react';
import type { LucideIcon } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/Tooltip';
import { toast } from '@/components/ui/use-toast';
import { cn } from '@/lib/utils';

type IconActionVariant = 'ghost' | 'secondary';

const VARIANT_CLASSES: Record<IconActionVariant, string> = {
  ghost: 'h-8 w-8 text-muted-foreground hover:text-foreground',
  secondary: 'h-9 w-9',
};

const LOCKED_CLASSES = 'cursor-default text-muted-foreground/50 hover:text-muted-foreground/50';

interface IconActionProps extends Omit<ComponentProps<typeof Button>, 'variant' | 'size' | 'children' | 'asChild'> {
  icon: LucideIcon;
  label: string;
  variant?: IconActionVariant;
  destructive?: boolean;
  iconClassName?: string | undefined;
  lockedReason?: string | undefined;
}

function lockedProps(reason: string): Pick<ComponentProps<typeof Button>, 'type' | 'aria-disabled' | 'onClick' | 'onPointerDown' | 'onKeyDown'> {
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

export function IconAction({ icon: Icon, label, variant = 'ghost', destructive = false, className, iconClassName, lockedReason, ...props }: IconActionProps) {
  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <Button
          type="button"
          variant={variant}
          size="icon"
          aria-label={label}
          className={cn(VARIANT_CLASSES[variant], destructive && 'hover:text-destructive-text', className, lockedReason !== undefined && LOCKED_CLASSES)}
          {...props}
          {...(lockedReason === undefined ? {} : lockedProps(lockedReason))}
        >
          <Icon className={cn('h-4 w-4', iconClassName)} aria-hidden="true" />
        </Button>
      </TooltipTrigger>
      <TooltipContent>{lockedReason ?? label}</TooltipContent>
    </Tooltip>
  );
}

interface IconLinkProps {
  icon: LucideIcon;
  label: string;
  href: string;
  className?: string | undefined;
}

export function IconLink({ icon: Icon, label, href, className }: IconLinkProps) {
  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <Button variant="ghost" size="icon" className={cn(VARIANT_CLASSES.ghost, className)} asChild>
          <a href={href} target="_blank" rel="noopener noreferrer" aria-label={label}>
            <Icon className="h-4 w-4" aria-hidden="true" />
          </a>
        </Button>
      </TooltipTrigger>
      <TooltipContent>{label}</TooltipContent>
    </Tooltip>
  );
}
