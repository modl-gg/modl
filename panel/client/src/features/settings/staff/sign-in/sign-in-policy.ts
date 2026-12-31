import type { SignInMethodId } from '@/features/auth/sign-in';

export const SIGN_IN_METHODS = ['email-code', 'password'] as const satisfies readonly SignInMethodId[];

export const SIGN_IN_METHOD_LABEL_KEYS: Record<SignInMethodId, string> = {
  'email-code': 'settings.signIn.emailCode',
  password: 'settings.signIn.password',
};

export function signInMethodOf(value: string): SignInMethodId | undefined {
  return SIGN_IN_METHODS.find((method) => method === value);
}

export function ownerPasswordMissingFor(method: SignInMethodId, ownerHasPassword: boolean): boolean {
  return method === 'password' && !ownerHasPassword;
}
