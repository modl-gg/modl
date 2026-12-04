export type ProofKind = 'password' | 'code' | 'email-code' | 'confirmation-code';

export type EmailChangeProofKind = Exclude<ProofKind, 'confirmation-code'>;

export type SensitiveOperation = 'change-password' | 'manage-totp' | 'add-credential' | 'remove-credential';

export interface ProofFactors {
  readonly totpEnabled: boolean;
  readonly hasPassword: boolean;
  readonly emailChangeProof: EmailChangeProofKind;
}

export function passwordOperation(factors: ProofFactors): SensitiveOperation {
  return factors.hasPassword ? 'change-password' : 'add-credential';
}

export function authenticatorOperation(factors: ProofFactors): SensitiveOperation {
  return factors.totpEnabled ? 'manage-totp' : 'add-credential';
}

export function proofKindFor(operation: SensitiveOperation, factors: ProofFactors): ProofKind {
  switch (operation) {
    case 'change-password':
      return 'password';
    case 'manage-totp':
      return 'code';
    case 'add-credential':
    case 'remove-credential':
      return factors.emailChangeProof === 'email-code' ? 'confirmation-code' : factors.emailChangeProof;
  }
}
