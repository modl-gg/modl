import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Notice } from '@/components/ui/notice';

interface VoiceLoadFailureProps {
  readonly message: string;
  readonly onRetry: () => void;
}

export function VoiceLoadFailure({ message, onRetry }: VoiceLoadFailureProps) {
  const { t } = useTranslation();
  return (
    <div className="flex items-center justify-between gap-3">
      <Notice variant="error" announce className="flex-1">{message}</Notice>
      <Button type="button" variant="outline" size="sm" onClick={onRetry}>{t('common.retry')}</Button>
    </div>
  );
}
