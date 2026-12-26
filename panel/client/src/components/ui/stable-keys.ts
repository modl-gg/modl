export interface Keyed<T> {
  key: string;
  item: T;
}

export function keyByContent<T>(items: readonly T[], contentKeyOf: (item: T) => string): Keyed<T>[] {
  const occurrences = new Map<string, number>();
  return items.map((item) => {
    const contentKey = contentKeyOf(item);
    const occurrence = occurrences.get(contentKey) ?? 0;
    occurrences.set(contentKey, occurrence + 1);
    return { key: `${contentKey}#${String(occurrence)}`, item };
  });
}
