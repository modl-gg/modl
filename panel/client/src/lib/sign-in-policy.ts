import type { SignInMethodId } from '@/hooks/data/sign-in';

export function ownerPasswordMissingFor(method: SignInMethodId, ownerHasPassword: boolean): boolean {
  return method === 'password' && !ownerHasPassword;
}
