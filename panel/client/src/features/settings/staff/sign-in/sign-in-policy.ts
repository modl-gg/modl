import type { SignInMethodId } from '@/features/auth/sign-in';

export function ownerPasswordMissingFor(method: SignInMethodId, ownerHasPassword: boolean): boolean {
  return method === 'password' && !ownerHasPassword;
}
