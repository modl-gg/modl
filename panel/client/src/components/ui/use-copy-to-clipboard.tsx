import { useCallback, useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { toast } from '@/components/ui/use-toast';
import { copyText } from '@/lib/browser/copy-text';

const COPIED_FEEDBACK_MS = 2000;

export interface CopyToClipboard {
  copy: (value: string | Promise<string>, origin?: Element | null) => Promise<boolean>;
  copiedValue: string | null;
}

export function useCopyToClipboard(failureMessage: string): CopyToClipboard {
  const { t } = useTranslation();
  const [copiedValue, setCopiedValue] = useState<string | null>(null);
  const resetTimerRef = useRef<number | undefined>(undefined);

  useEffect(() => () => { window.clearTimeout(resetTimerRef.current); }, []);

  const copy = useCallback(async (value: string | Promise<string>, origin: Element | null = null): Promise<boolean> => {
    if (!(await copyText(value, origin))) {
      toast({ title: t('toast.error'), description: failureMessage, variant: 'destructive' });
      return false;
    }
    setCopiedValue(await value);
    window.clearTimeout(resetTimerRef.current);
    resetTimerRef.current = window.setTimeout(() => { setCopiedValue(null); }, COPIED_FEEDBACK_MS);
    return true;
  }, [failureMessage, t]);

  return { copy, copiedValue };
}
