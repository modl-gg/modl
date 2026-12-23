import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { ActionForm } from '@/components/ui/action-form';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';

export const REASON_MAX_LENGTH = 500;

interface VoiceReasonDialogProps {
  readonly title: string;
  readonly action: string;
  readonly destructive?: boolean;
  readonly pending: boolean;
  readonly onSubmit: (reason: string) => void;
  readonly onClose: () => void;
}

export function VoiceReasonDialog({ title, action, destructive = false, pending, onSubmit, onClose }: VoiceReasonDialogProps) {
  const { t } = useTranslation();
  const [reason, setReason] = useState('');
  const trimmed = reason.trim();
  const canSubmit = trimmed !== '' && trimmed.length <= REASON_MAX_LENGTH && !pending;
  const submit = () => { if (canSubmit) onSubmit(trimmed); };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent aria-describedby={undefined} className="max-w-md">
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        <ActionForm action={{ submit, canSubmit }} className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor="voice-action-reason">{t('voiceClip.reason')}</Label>
            <Textarea id="voice-action-reason" value={reason} maxLength={REASON_MAX_LENGTH} rows={3}
              onChange={(event) => { setReason(event.target.value); }} />
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={onClose}>{t('common.cancel')}</Button>
            <Button type="submit" variant={destructive ? 'destructive' : 'default'} disabled={!canSubmit}>
              {pending && <Loader2 className="animate-spin" aria-hidden="true" />}
              {action}
            </Button>
          </DialogFooter>
        </ActionForm>
      </DialogContent>
    </Dialog>
  );
}
