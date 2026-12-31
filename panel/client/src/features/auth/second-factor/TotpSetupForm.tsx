import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { QRCodeSVG } from 'qrcode.react';
import { Button } from '@/components/ui/Button';
import { CopyButton } from '@/components/ui/CopyButton';
import { DialogFooter } from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import type { TotpEnrollment } from '@/features/auth/sign-in';

const QR_CODE_SIZE = 192;
const QR_QUIET_ZONE_MODULES = 4;
const SHORTEST_CODE = 6;

interface TotpSetupFormProps {
  enrollment: TotpEnrollment;
  failure: string | null;
  confirming: boolean;
  onConfirm: (code: string) => void;
  onCancel: () => void;
}

export function TotpSetupForm({ enrollment, failure, confirming, onConfirm, onCancel }: TotpSetupFormProps) {
  const { t } = useTranslation();
  const codeId = useId();
  const [code, setCode] = useState('');

  return (
    <form
      className="space-y-4"
      onSubmit={(event) => {
        event.preventDefault();
        onConfirm(code);
      }}
    >
      <p className="text-sm text-muted-foreground">{t('settings.authenticator.scan')}</p>
      <QRCodeSVG
        value={enrollment.keyUri}
        size={QR_CODE_SIZE}
        marginSize={QR_QUIET_ZONE_MODULES}
        title={t('settings.authenticator.qrCode')}
        className="max-w-full rounded-md"
      />
      <div className="flex items-center gap-2">
        <code className="flex-1 break-all rounded-md bg-field px-3 py-2 font-mono text-sm" aria-label={t('settings.authenticator.key')}>
          {enrollment.secret}
        </code>
        <CopyButton
          value={enrollment.secret}
          label={t('settings.authenticator.copyKey')}
          failureMessage={t('settings.authenticator.copyFailed')}
        />
      </div>
      <a className="inline-block text-sm text-primary underline" href={enrollment.keyUri}>{t('settings.authenticator.openApp')}</a>
      <div className="space-y-2">
        <Label htmlFor={codeId}>{t('settings.authenticator.confirmCode')}</Label>
        <Input
          id={codeId}
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={16}
          value={code}
          onChange={(event) => { setCode(event.target.value); }}
        />
      </div>
      {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
      <DialogFooter>
        <Button type="button" variant="secondary" disabled={confirming} onClick={onCancel}>{t('common.cancel')}</Button>
        <Button type="submit" disabled={confirming || code.trim().length < SHORTEST_CODE}>
          {confirming && <Loader2 className="animate-spin" aria-hidden="true" />}
          {t('pages.secondFactor.submit')}
        </Button>
      </DialogFooter>
    </form>
  );
}
