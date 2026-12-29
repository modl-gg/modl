import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { ActionForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/Dialog';
import { Label } from '@/components/ui/Label';
import { Textarea } from '@/components/ui/Textarea';
import { maxLengthOf } from '@/api/proto-bounds';
import { PreserveVoiceClipRequestSchema } from '@proto/modl/v1/voice_panel_pb.ts';

const REASON_MAX_LENGTH = maxLengthOf(PreserveVoiceClipRequestSchema.field.reason);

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
  const reasonId = useId();
  const [reason, setReason] = useState('');
  const trimmed = reason.trim();
  const canSubmit = trimmed !== '' && trimmed.length <= REASON_MAX_LENGTH && !pending;
  const submit = () => { if (canSubmit) onSubmit(trimmed); };
  const close = () => { if (!pending) onClose(); };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) close(); }}>
      <DialogContent aria-describedby={undefined} className="max-w-md">
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        <ActionForm action={{ submit, canSubmit }} className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor={reasonId}>{t('voiceClip.reason')}</Label>
            <Textarea id={reasonId} value={reason} maxLength={REASON_MAX_LENGTH} rows={3}
              onChange={(event) => { setReason(event.target.value); }} />
          </div>
          <DialogFooter>
            <Button type="button" variant="secondary" disabled={pending} onClick={close}>{t('common.cancel')}</Button>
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
