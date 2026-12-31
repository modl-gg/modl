import type { TFunction } from 'i18next';
import type { ApiFieldViolation } from '@/api/http-error.ts';

export function violationText({ code }: ApiFieldViolation, label: string, t: TFunction): string {
  if (code === 'INVALID_EMAIL') return t('submitTicket.invalidEmailDesc');
  if (code === 'REQUIRED') return t('submitTicket.requiredFieldMissingDesc', { label });
  return t('refusals.formChanged', { label });
}
