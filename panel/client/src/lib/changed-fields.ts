import { sameValue } from './settings-save-model.ts';

export function changedFields<T extends object>(opened: T, edited: T): Partial<T> {
  const changes: Partial<T> = {};
  for (const key in edited) {
    if (!sameValue(opened[key], edited[key])) {
      changes[key] = edited[key];
    }
  }
  return changes;
}
