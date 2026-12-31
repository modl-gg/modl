import { useTranslation } from 'react-i18next';
import { Minus, Plus } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';

interface ZoomButtonsProps {
  readonly scale: number;
  readonly fitted: boolean;
  readonly onZoom: (direction: 1 | -1) => void;
  readonly onToggleFit: () => void;
}

export function ZoomButtons({ scale, fitted, onZoom, onToggleFit }: ZoomButtonsProps) {
  const { t } = useTranslation();
  return (
    <>
      <IconAction icon={Minus} label={t('attachment.zoomOut')} onClick={() => { onZoom(-1); }} />
      <Button
        variant="ghost"
        size="sm"
        className="h-8 w-14 px-0 tabular-nums text-muted-foreground hover:text-foreground"
        aria-label={fitted ? t('attachment.actualSize') : t('attachment.fit')}
        disabled={fitted && scale === 1}
        onClick={onToggleFit}
      >
        {`${Math.round(scale * 100)}%`}
      </Button>
      <IconAction icon={Plus} label={t('attachment.zoomIn')} onClick={() => { onZoom(1); }} />
    </>
  );
}
