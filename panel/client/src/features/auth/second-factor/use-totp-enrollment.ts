import { useState } from 'react';
import { useConfirmTotp, useStartTotpEnrollment, type TotpEnrollment } from '@/features/auth/sign-in';
import { useAuthFailureMessage } from '@/features/auth/use-auth-failure-message';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import type { ProofKind } from '@/features/auth/second-factor/reauthentication';
import { authFailureOf } from '@/features/auth/auth-errors';
import { apiErrorCode } from '@/api/http-error';

export function useTotpEnrollment(proofKind: ProofKind, onDone: () => void) {
  const failureMessage = useAuthFailureMessage();
  const start = useStartTotpEnrollment();
  const confirm = useConfirmTotp();
  const [pending, setPending] = useState<TotpEnrollment | null>(null);
  const [codes, setCodes] = useState<readonly string[] | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const { run, request } = useCredentialProof((error) => { setFailure(failureMessage(error)); });

  const begin = async () => {
    setFailure(null);
    await run(proofKind, async (proof) => {
      setPending(await start.mutateAsync(proof));
    });
  };

  const finish = async (code: string) => {
    setFailure(null);
    try {
      setCodes(await confirm.mutateAsync(code));
    } catch (error) {
      setFailure(failureMessage(error));
      if (authFailureOf(apiErrorCode(error)) === 'enrollment-expired') setPending(null);
    }
  };

  const cancel = () => {
    setPending(null);
    setFailure(null);
  };

  const close = () => {
    setCodes(null);
    setPending(null);
    onDone();
  };

  return { pending, codes, failure, proofRequest: request, starting: start.isPending, confirming: confirm.isPending, begin, finish, cancel, close };
}
