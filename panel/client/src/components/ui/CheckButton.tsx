import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { CheckStatus } from '@/components/ui/CheckStatus';

interface CheckButtonProps {
  label: string;
  pending: boolean;
  disabled?: boolean;
  passed: boolean | null;
  hint?: string | undefined;
  size?: 'default' | 'sm';
  onClick: () => void;
}

export function CheckButton({ label, pending, disabled = false, passed, hint, size = 'default', onClick }: CheckButtonProps) {
  return (
    <div className="flex items-center gap-3">
      <Button type="button" variant="secondary" size={size} disabled={disabled || pending} onClick={onClick}>
        {pending && <Loader2 className="animate-spin" aria-hidden="true" />}
        {label}
      </Button>
      <span role="status" className="flex items-center">{!pending && passed !== null && <CheckStatus state={passed ? 'passed' : 'failed'} />}</span>
      {hint !== undefined && <p className="text-label text-muted-foreground">{hint}</p>}
    </div>
  );
}
