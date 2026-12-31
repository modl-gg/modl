import { randomId } from '@/lib/random-id.ts';

export function newSettingsEntryId(prefix: string): string {
  return `${prefix}_${randomId()}`;
}
