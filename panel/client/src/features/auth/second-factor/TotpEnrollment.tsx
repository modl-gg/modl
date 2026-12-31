import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Notice } from '@/components/ui/Notice';
import type { ProofKind } from '@/features/auth/second-factor/reauthentication';
import { useTotpEnrollment } from '@/features/auth/second-factor/use-totp-enrollment';
import { CredentialProofDialog } from './CredentialProofDialog';
import { RecoveryCodesPanel } from './RecoveryCodesPanel';
import { TotpSetupForm } from './TotpSetupForm';

interface TotpEnrollmentProps {
  proofKind: ProofKind;
  startLabel: string;
  onDone: () => void;
}

export function TotpEnrollment({ proofKind, startLabel, onDone }: TotpEnrollmentProps) {
  const { t } = useTranslation();
  const { pending, codes, failure, proofRequest, starting, confirming, begin, finish, cancel, close } = useTotpEnrollment(proofKind, onDone);

  if (codes !== null) {
    return (
      <div className="space-y-3">
        <p className="text-sm font-medium">{t('settings.authenticator.codesTitle')}</p>
        <RecoveryCodesPanel codes={codes} onSaved={close} />
      </div>
    );
  }
  if (pending !== null) {
    return <TotpSetupForm enrollment={pending} failure={failure} confirming={confirming} onConfirm={(code) => { void finish(code); }} onCancel={cancel} />;
  }
  return (
    <div className="space-y-3">
      {failure !== null && <Notice variant="error" announce>{failure}</Notice>}
      <Button type="button" variant="secondary" size="sm" onClick={() => { void begin(); }} disabled={starting}>{startLabel}</Button>
      <CredentialProofDialog request={proofRequest} />
    </div>
  );
}
