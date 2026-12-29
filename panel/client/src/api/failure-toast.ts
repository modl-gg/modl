import { toast } from '@/components/ui/use-toast';
import { isFeedbackShown } from '@/api/http-error';

interface FailureToastContent {
  title: string;
  description?: string;
}

export function toastFailure(error: unknown, content: FailureToastContent): void {
  if (isFeedbackShown(error)) return;
  toast({ ...content, variant: 'destructive' });
}
