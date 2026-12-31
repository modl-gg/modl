import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Eye, EyeOff } from 'lucide-react';
import { Field } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { TrashSolid } from '@/components/ui/solid-icons';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { WEBHOOK_LIMITS } from '@/features/settings/limits';

const WEBHOOK_URL_PLACEHOLDER = 'https://discord.com/api/webhooks/...';

interface WebhookUrlFieldProps {
  replacement: string | null;
  savedSuffix: string | null;
  disabled: boolean;
  onChange: (replacement: string | null) => void;
}

export function WebhookUrlField({ replacement, savedSuffix, disabled, onChange }: WebhookUrlFieldProps) {
  const { t } = useTranslation();
  const confirmation = useConfirmation();
  const [shown, setShown] = useState(false);
  const typed = replacement !== null && replacement !== '';
  const removed = replacement === '';

  const confirmRemoval = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.webhook.removeWebhookUrlTitle'),
      description: t('settings.webhook.removeWebhookUrlDesc'),
      action: t('settings.webhook.removeWebhookUrl'),
      destructive: true,
    });
    if (confirmed) onChange('');
  };

  return (
    <Field layout="wide" label={t('settings.webhook.webhookUrl')} hint={removed ? t('settings.webhook.webhookUrlRemoved') : null}>
      {(control) => (
        <div className="flex items-center gap-2">
          <Input
            {...control}
            type={shown ? 'text' : 'password'}
            autoComplete="off"
            placeholder={savedSuffix === null || removed ? WEBHOOK_URL_PLACEHOLDER : t('settings.webhook.webhookUrlSaved', { suffix: savedSuffix })}
            value={replacement ?? ''}
            maxLength={WEBHOOK_LIMITS.urlLength}
            onChange={(event) => { onChange(event.target.value === '' ? null : event.target.value); }}
            disabled={disabled}
          />
          {typed && (
            <IconAction
              variant="secondary"
              icon={shown ? EyeOff : Eye}
              label={t(shown ? 'settings.webhook.hideUrl' : 'settings.webhook.showUrl')}
              onClick={() => { setShown(!shown); }}
            />
          )}
          {!disabled && savedSuffix !== null && replacement === null && (
            <IconAction variant="secondary" icon={TrashSolid} label={t('settings.webhook.removeWebhookUrl')} destructive onClick={() => { void confirmRemoval(); }} />
          )}
          {confirmation.dialog}
        </div>
      )}
    </Field>
  );
}
