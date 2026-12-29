import { z } from '@/lib/zod';
import { isValidSetupCode } from '@/features/setup/setup-code';

export function trimmedEmail(error: string) {
  return z.string().trim().pipe(z.email({ error }));
}

export function signInEmail(error: string) {
  return z.string().trim().pipe(z.email({ pattern: z.regexes.html5Email, error }));
}

export function setupCode(error: string) {
  return z.string().refine(isValidSetupCode, { error });
}
