export interface Orderable {
  id: string;
  ordinal: number;
}

export function applyDraft<T extends Orderable>(sorted: readonly T[], draft: readonly string[] | null): T[] {
  if (draft === null) return [...sorted];
  const byId = new Map(sorted.map((item) => [item.id, item]));
  const drafted = draft.flatMap((id) => {
    const item = byId.get(id);
    return item ? [item] : [];
  });
  const draftedIds = new Set(draft);
  return [...drafted, ...sorted.filter((item) => !draftedIds.has(item.id))];
}
