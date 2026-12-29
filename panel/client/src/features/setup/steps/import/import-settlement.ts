import type { ImportStatusId } from '@/features/setup/steps/import/hosted-import';

const SETTLED: ReadonlySet<ImportStatusId> = new Set<ImportStatusId>(['completed', 'abandoned']);

export function importSettled(previous: ImportStatusId | undefined, next: ImportStatusId): boolean {
  return previous !== undefined && SETTLED.has(next) && !SETTLED.has(previous);
}
