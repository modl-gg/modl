import { authFailureOf, profileRejectionKey } from '../../lib/auth-errors.ts';

export type InvitationFormRefusal = 'display-name' | 'password-missing' | 'credentials';

const PASSWORD_REQUIRED_CODE = 'PASSWORD_REQUIRED';

export function invitationFormRefusalOf(code: string | null): InvitationFormRefusal | null {
  if (profileRejectionKey(code) !== null) return 'display-name';
  if (code === PASSWORD_REQUIRED_CODE) return 'password-missing';
  return authFailureOf(code) === null ? null : 'credentials';
}
