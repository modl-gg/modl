import { useEffect, useEffectEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { useFileGone } from '../file-presence';
import type { FailedPreview } from './ViewerStage';

export type PreviewProblem = 'unreadable' | 'tooLarge';

const MESSAGES: Readonly<Record<PreviewProblem, string>> = {
  unreadable: 'attachment.unreadable',
  tooLarge: 'attachment.tooLarge',
};

export function PreviewFailure({ problem, downloadUrl, onShown, onDownload }: { readonly problem: PreviewProblem } & FailedPreview) {
  const { t } = useTranslation();
  const reportShown = useEffectEvent(onShown);
  useEffect(() => { reportShown(); }, []);
  const { data: gone, isPending } = useFileGone(downloadUrl);
  if (isPending) return null;
  return (
    <div className="flex h-full flex-col items-center justify-center gap-3 px-6 text-center text-sm">
      <p role="alert">{t(gone === true ? 'attachment.missing' : MESSAGES[problem])}</p>
      {gone !== true && <Button variant="secondary" size="sm" onClick={onDownload}>{t('attachment.download')}</Button>}
    </div>
  );
}
