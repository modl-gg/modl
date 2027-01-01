import { useState } from 'react';

export interface RecentRecords<T> {
  readonly shown: readonly T[];
  readonly hasMore: boolean;
  readonly isExpanded: boolean;
  readonly showAll: () => void;
}

interface RecentRecordsOptions<T> {
  readonly records: readonly T[];
  readonly recent: readonly T[];
  readonly idOf: (record: T) => string;
  readonly requiredId?: string | undefined;
  readonly moreExist?: boolean;
}

export function useRecentRecords<T>({ records, recent, idOf, requiredId, moreExist = false }: RecentRecordsOptions<T>): RecentRecords<T> {
  const [isExpanded, setIsExpanded] = useState(false);
  const recentIds = new Set(recent.map(idOf));
  const [firstShownIds] = useState(recentIds);
  const isShown = (id: string) => isExpanded || recentIds.has(id) || firstShownIds.has(id);
  if (requiredId !== undefined && !isShown(requiredId)) setIsExpanded(true);
  const shown = records.filter((record) => isShown(idOf(record)));

  return { shown, hasMore: shown.length < records.length || (moreExist && !isExpanded), isExpanded, showAll: () => { setIsExpanded(true); } };
}
