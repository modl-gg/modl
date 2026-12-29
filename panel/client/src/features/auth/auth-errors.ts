export type AuthFailure =
  | 'invalid-credentials'
  | 'too-many-attempts'
  | 'busy'
  | 'method-changed'
  | 'code-invalid'
  | 'challenge-expired'
  | 'reset-link-invalid'
  | 'password-policy'
  | 'current-password-invalid'
  | 'reauthentication-required'
  | 'enrollment-expired'
  | 'last-factor'
  | 'owner-password-required'
  | 'owner-factor-required'
  | 'passkey-limit'
  | 'passkey-address'
  | 'passkey-registration'
  | 'passkey-not-recognized'
  | 'passkey-account-not-authorized'
  | 'passkey-expired'
  | 'passkey-other-account';

const FAILURES_BY_CODE: ReadonlyMap<string, AuthFailure> = new Map<string, AuthFailure>([
  ['INVALID_CREDENTIALS', 'invalid-credentials'],
  ['TOO_MANY_ATTEMPTS', 'too-many-attempts'],
  ['RATE_LIMITED', 'too-many-attempts'],
  ['PASSWORD_HASHING_BUSY', 'busy'],
  ['SIGN_IN_METHOD_DISABLED', 'method-changed'],
  ['SECOND_FACTOR_INVALID', 'code-invalid'],
  ['LOGIN_CODE_INVALID', 'code-invalid'],
  ['SIGN_IN_CHALLENGE_EXPIRED', 'challenge-expired'],
  ['RESET_LINK_INVALID', 'reset-link-invalid'],
  ['PASSWORD_POLICY', 'password-policy'],
  ['CURRENT_PASSWORD_INVALID', 'current-password-invalid'],
  ['REAUTHENTICATION_REQUIRED', 'reauthentication-required'],
  ['TOTP_ENROLLMENT_EXPIRED', 'enrollment-expired'],
  ['LAST_SECOND_FACTOR', 'last-factor'],
  ['OWNER_PASSWORD_REQUIRED', 'owner-password-required'],
  ['OWNER_SECOND_FACTOR_REQUIRED', 'owner-factor-required'],
  ['PASSKEY_LIMIT_REACHED', 'passkey-limit'],
  ['PASSKEY_ADDRESS_UNSUPPORTED', 'passkey-address'],
  ['PASSKEY_REGISTRATION_FAILED', 'passkey-registration'],
  ['PASSKEY_NOT_RECOGNIZED', 'passkey-not-recognized'],
  ['PASSKEY_ACCOUNT_NOT_AUTHORIZED', 'passkey-account-not-authorized'],
  ['PASSKEY_CEREMONY_EXPIRED', 'passkey-expired'],
  ['PASSKEY_OTHER_ACCOUNT', 'passkey-other-account'],
]);

export const AUTH_FAILURE_KEYS: Readonly<Record<AuthFailure, string>> = {
  'invalid-credentials': 'auth.invalidCredentials',
  'too-many-attempts': 'auth.tooManyAttempts',
  busy: 'auth.busy',
  'method-changed': 'auth.methodChanged',
  'code-invalid': 'pages.secondFactor.invalid',
  'challenge-expired': 'pages.secondFactor.expired',
  'reset-link-invalid': 'pages.resetPassword.invalid',
  'password-policy': 'auth.passwordRules',
  'current-password-invalid': 'settings.password.currentInvalid',
  'reauthentication-required': 'settings.reauth.signInAgain',
  'enrollment-expired': 'settings.authenticator.expired',
  'last-factor': 'settings.authenticator.lastFactor',
  'owner-password-required': 'settings.signIn.ownerPasswordRequired',
  'owner-factor-required': 'settings.signIn.ownerFactorRequired',
  'passkey-limit': 'settings.passkey.limitReached',
  'passkey-address': 'pages.secondFactor.passkeyNeedsPanelDomain',
  'passkey-registration': 'settings.passkey.registerFailed',
  'passkey-not-recognized': 'auth.passkeyNotRecognized',
  'passkey-account-not-authorized': 'auth.passkeyAccountNotAuthorized',
  'passkey-expired': 'auth.passkeyExpired',
  'passkey-other-account': 'auth.passkeyOtherAccount',
};

export function authFailureOf(code: string | null): AuthFailure | null {
  return code === null ? null : FAILURES_BY_CODE.get(code) ?? null;
}

export function authFailureKey(code: string | null, fallbackKey: string): string {
  const failure = authFailureOf(code);
  return failure === null ? fallbackKey : AUTH_FAILURE_KEYS[failure];
}

const SECONDS_PER_MINUTE = 60;

export function minutesUntilRetry(retryAfterSeconds: number | null): number {
  return Math.max(1, Math.ceil((retryAfterSeconds ?? SECONDS_PER_MINUTE) / SECONDS_PER_MINUTE));
}

export type LoginLinkFailure = 'expired' | 'rate-limited' | 'unavailable';

const LOGIN_LINK_FAILURES_BY_CODE: ReadonlyMap<string, LoginLinkFailure> = new Map<string, LoginLinkFailure>([
  ['LOGIN_LINK_INVALID', 'expired'],
  ['INVALID_ARGUMENT', 'expired'],
  ['NOT_FOUND', 'expired'],
  ['RATE_LIMITED', 'rate-limited'],
  ['TOO_MANY_ATTEMPTS', 'rate-limited'],
]);

export function loginLinkFailureOf(code: string | null): LoginLinkFailure {
  return code === null ? 'unavailable' : LOGIN_LINK_FAILURES_BY_CODE.get(code) ?? 'unavailable';
}

export type StaffTwoFactorLinkFailure = 'invalid' | 'failed';

const STAFF_TWO_FACTOR_LINK_INVALID_CODES: ReadonlySet<string> = new Set(['TWO_FACTOR_LINK_INVALID', 'INVALID_ARGUMENT', 'NOT_FOUND']);

export function staffTwoFactorLinkFailureOf(code: string | null): StaffTwoFactorLinkFailure {
  return code !== null && STAFF_TWO_FACTOR_LINK_INVALID_CODES.has(code) ? 'invalid' : 'failed';
}

const PROFILE_REJECTION_KEYS: ReadonlyMap<string, string> = new Map<string, string>([
  ['STAFF_USERNAME_INVALID', 'settings.profileRejected.displayNameInvalid'],
  ['STAFF_USERNAME_TAKEN', 'settings.profileRejected.displayNameTaken'],
  ['STAFF_USERNAME_RESERVED', 'settings.profileRejected.displayNameReserved'],
  ['PROFILE_LANGUAGE_UNSUPPORTED', 'settings.profileRejected.languageUnsupported'],
  ['PROFILE_DATE_FORMAT_UNSUPPORTED', 'settings.profileRejected.dateFormatUnsupported'],
]);

export function profileRejectionKey(code: string | null): string | null {
  return code === null ? null : PROFILE_REJECTION_KEYS.get(code) ?? null;
}
