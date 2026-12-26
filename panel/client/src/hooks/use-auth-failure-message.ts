import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { authFailureKey, minutesUntilRetry } from '@/lib/auth-errors';
import { ApiHttpError, apiErrorCode } from '@/lib/http-error';

function retryAfterSecondsOf(error: unknown): number | null {
  return error instanceof ApiHttpError ? error.retryAfterSeconds : null;
}

export function useAuthFailureMessage(fallbackKey = 'toast.error'): (error: unknown) => string {
  const { t } = useTranslation();
  return useCallback(
    (error: unknown) => t(authFailureKey(apiErrorCode(error), fallbackKey), { minutes: minutesUntilRetry(retryAfterSecondsOf(error)) }),
    [fallbackKey, t],
  );
}
