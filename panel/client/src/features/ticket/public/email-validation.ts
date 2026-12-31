const LOCAL_PART = String.raw`[^\s\p{Cc}()<>,;:\\"\[\]@.]+`;
const DOMAIN_LABEL = String.raw`[\p{L}\p{Nd}\-]+`;
const EMAIL_REGEX = new RegExp(String.raw`^${LOCAL_PART}(?:\.${LOCAL_PART})*@${DOMAIN_LABEL}(?:\.${DOMAIN_LABEL})+$`, 'u');
const MAX_EMAIL_LENGTH = 254;

export function normalizeEmail(email: string | undefined | null): string | null {
  if (typeof email !== 'string') {
    return null;
  }

  const normalized = email.trim().toLowerCase();
  return normalized.length > 0 ? normalized : null;
}

export function isValidEmail(email: string | undefined | null): boolean {
  const normalized = normalizeEmail(email);
  if (!normalized || normalized.length > MAX_EMAIL_LENGTH) {
    return false;
  }

  return EMAIL_REGEX.test(normalized);
}
