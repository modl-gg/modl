import type { TFunction } from 'i18next';
import { apiErrorCode } from '@/lib/http-error';

export function rejectionTextOf(keys: Readonly<Record<string, string>>, t: TFunction): (error: unknown) => string | null {
  const keyByCode = new Map(Object.entries(keys));
  return (error) => {
    const code = apiErrorCode(error);
    const key = code === null ? undefined : keyByCode.get(code);
    return key === undefined ? null : t(key);
  };
}
