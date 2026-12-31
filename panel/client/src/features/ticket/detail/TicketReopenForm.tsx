import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { Textarea } from '@/components/ui/Textarea';
import { Button } from '@/components/ui/Button';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import type { TicketReopen } from './use-ticket-reopen';

interface TicketReopenFormProps {
  reopen: TicketReopen;
  canReopen: boolean;
}

export function TicketReopenForm({ reopen, canReopen }: TicketReopenFormProps) {
  const { t } = useTranslation();

  return (
    <>
      <p className="text-sm text-muted-foreground">{t('ticket.reopen.locked')}</p>

      {canReopen && (
        <div className="mt-3 space-y-3">
          <Textarea
            aria-label={t('ticket.reopen.label')}
            className="field-sizing-content max-h-[40dvh] min-h-9 supports-[field-sizing:content]:resize-none"
            placeholder={t('ticket.reopen.placeholder')}
            maxLength={MESSAGE_MAX_LENGTH}
            value={reopen.text}
            onChange={(event) => {
              reopen.setText(event.target.value);
            }}
          />

          <div className="flex justify-end">
            <Button variant="default" size="sm" disabled={reopen.isReopening} onClick={reopen.reopen}>
              {reopen.isReopening && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
              {t('ticket.reopen.submit')}
            </Button>
          </div>
        </div>
      )}
    </>
  );
}
