import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { Checkbox } from '@/components/ui/Checkbox';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';

interface AcknowledgementNoticeProps {
  warning: string;
  needed: boolean;
  accepted: boolean;
  disabled: boolean;
  onAccept: (accepted: boolean) => void;
}

export function AcknowledgementNotice({ warning, needed, accepted, disabled, onAccept }: AcknowledgementNoticeProps) {
  const { t } = useTranslation();
  const id = useId();
  return (
    <Notice variant="warning">
      <div className="space-y-2">
        <p>{warning}</p>
        {needed && (
          <div className="flex items-center gap-2">
            <Checkbox
              id={id}
              checked={accepted}
              disabled={disabled}
              onCheckedChange={(checked) => {
                onAccept(checked === true);
              }}
            />
            <Label htmlFor={id} className="font-normal">{t('settings.ai.acknowledge')}</Label>
          </div>
        )}
      </div>
    </Notice>
  );
}
