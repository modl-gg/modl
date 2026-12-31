import { useEffect, useEffectEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import type { FailedPreview } from './ViewerStage';

export type PreviewProblem = 'unreadable' | 'tooLarge';

const MESSAGES: Readonly<Record<PreviewProblem, string>> = {
  unreadable: 'attachment.unreadable',
  tooLarge: 'attachment.tooLarge',
};

export function PreviewFailure({ problem, onShown, onDownload }: { readonly problem: PreviewProblem } & FailedPreview) {
  const { t } = useTranslation();
  const reportShown = useEffectEvent(onShown);
  useEffect(() => { reportShown(); }, []);
  return (
    <div className="flex h-full flex-col items-center justify-center gap-3 px-6 text-center text-sm">
      <p role="alert">{t(MESSAGES[problem])}</p>
      <Button variant="secondary" size="sm" onClick={onDownload}>{t('attachment.download')}</Button>
    </div>
  );
}
