import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { CheckStatus } from '@/components/ui/CheckStatus';
import { LOCKED_CLASSES, lockedProps } from '@/components/ui/locked-action';
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/Tooltip';
import { cn } from '@/lib/utils';

interface CheckButtonProps {
  label: string;
  pending: boolean;
  disabled?: boolean;
  lockedReason?: string | undefined;
  passed: boolean | null;
  hint?: string | undefined;
  inPageHeader?: boolean;
  onClick: () => void;
}

export function CheckButton({ label, pending, disabled = false, lockedReason, passed, hint, inPageHeader = false, onClick }: CheckButtonProps) {
  const button = (
    <Button
      type="button"
      variant="secondary"
      disabled={disabled || pending}
      className={cn(inPageHeader && 'h-9', lockedReason !== undefined && LOCKED_CLASSES)}
      onClick={onClick}
      {...(lockedReason === undefined ? {} : lockedProps(lockedReason))}
    >
      {pending && <Loader2 className="animate-spin" aria-hidden="true" />}
      {label}
    </Button>
  );
  return (
    <div className={cn('flex items-center gap-3', inPageHeader && 'flex-row-reverse')}>
      {lockedReason === undefined ? button : (
        <Tooltip>
          <TooltipTrigger asChild>{button}</TooltipTrigger>
          <TooltipContent>{lockedReason}</TooltipContent>
        </Tooltip>
      )}
      <span role="status" className="flex items-center empty:-mx-1.5">{!pending && passed !== null && <CheckStatus state={passed ? 'passed' : 'failed'} />}</span>
      {hint !== undefined && <p className="text-label text-muted-foreground">{hint}</p>}
    </div>
  );
}
