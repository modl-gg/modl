import { toast } from '@/hooks/use-toast';
import { isFeedbackShown } from '@/lib/http-error';

interface FailureToastContent {
  title: string;
  description?: string;
}

export function toastFailure(error: unknown, content: FailureToastContent): void {
  if (isFeedbackShown(error)) return;
  toast({ ...content, variant: 'destructive' });
}
