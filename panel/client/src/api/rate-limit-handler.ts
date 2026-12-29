import { z } from '@/lib/zod';
import i18n from '@/lib/i18n';
import { waitTimeText } from '@/api/wait-time';

const rateLimitResponseSchema = z.object({
  retryAfterSeconds: z.number().int().positive().optional().catch(undefined),
});

type RateLimitResponse = z.infer<typeof rateLimitResponseSchema>;

const NOTICE_INTERVAL_MS = 5000;
let lastNoticeAt = 0;

function waitTime(body: RateLimitResponse): string | null {
  return body.retryAfterSeconds === undefined ? null : waitTimeText(body.retryAfterSeconds, i18n.language);
}

export async function handleRateLimitResponse(response: Response): Promise<void> {
  const now = Date.now();
  if (now - lastNoticeAt < NOTICE_INTERVAL_MS) return;
  lastNoticeAt = now;
  const { toast } = await import('@/components/ui/use-toast');
  const body = rateLimitResponseSchema.safeParse(await response.json().catch(() => null));
  const time = body.success ? waitTime(body.data) : null;
  toast({
    title: i18n.t('toast.rateLimitExceeded'),
    description: time === null ? i18n.t('toast.rateLimitExceededDesc') : i18n.t('toast.rateLimitWait', { time }),
    variant: 'destructive',
  });
}
