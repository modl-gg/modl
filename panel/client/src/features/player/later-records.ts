import { useState } from 'react';
import { useInfiniteQuery, type InfiniteData, type QueryClient, type QueryKey } from '@tanstack/react-query';

export interface RecordPage<T> {
  readonly records: readonly T[];
  readonly nextCursor: string;
}

interface LoadedPages<T> extends RecordPage<T> {
  readonly pages: number;
}

export interface LaterRecords<T> {
  readonly records: readonly T[];
  readonly hasMore: boolean;
  readonly loading: boolean;
  readonly error: Error | null;
  readonly load: () => void;
}

interface LaterRecordsOptions<T> {
  readonly ownerKey: readonly [string, string, string];
  readonly firstCursor: string;
  readonly fetchPage: (cursor: string, signal: AbortSignal) => Promise<RecordPage<T>>;
}

export async function loadPages<T>(
  fetchPage: (cursor: string) => Promise<RecordPage<T>>, firstCursor: string, pages: number,
): Promise<LoadedPages<T>> {
  let page = await fetchPage(firstCursor);
  const records = [...page.records];
  let loaded = 1;
  while (loaded < pages && page.nextCursor !== '') {
    page = await fetchPage(page.nextCursor);
    records.push(...page.records);
    loaded += 1;
  }
  return { records, nextCursor: page.nextCursor, pages: loaded };
}

type LoadedList = InfiniteData<LoadedPages<unknown>, string>;

export function pagesToLoad(client: QueryClient, ownerKey: QueryKey, queryKey: QueryKey, cursor: string): number {
  const current = client.getQueryData<LoadedList>(queryKey);
  if (current !== undefined) return current.pages[current.pageParams.indexOf(cursor)]?.pages ?? 1;
  const loaded = client.getQueriesData<LoadedList>({ queryKey: ownerKey })
    .map(([, list]) => list?.pages.reduce((total, { pages }) => total + pages, 0) ?? 0);
  return Math.max(1, ...loaded);
}

export function useLaterRecords<T>({ ownerKey, firstCursor, fetchPage }: LaterRecordsOptions<T>): LaterRecords<T> {
  const owner = ownerKey.join(' ');
  const [requestedOwner, setRequestedOwner] = useState<string | null>(null);
  const exist = firstCursor !== '';
  const requested = requestedOwner === owner;
  const query = useInfiniteQuery({
    queryKey: [...ownerKey, firstCursor],
    initialPageParam: firstCursor,
    queryFn: async ({ client, pageParam, queryKey, signal }) =>
      loadPages(async (cursor) => fetchPage(cursor, signal), pageParam, pagesToLoad(client, ownerKey, queryKey, pageParam)),
    getNextPageParam: (page) => page.nextCursor || undefined,
    enabled: requested && exist,
    staleTime: 30_000,
    placeholderData: (previous, previousQuery) =>
      (previousQuery?.queryKey.slice(0, ownerKey.length).join(' ') === owner ? previous : undefined),
  });
  const load = () => {
    if (!requested) setRequestedOwner(owner);
    else if (query.hasNextPage && !query.isPlaceholderData) void query.fetchNextPage();
    else void query.refetch();
  };
  return {
    records: exist ? query.data?.pages.flatMap((page) => page.records) ?? [] : [],
    hasMore: exist && (query.data === undefined || query.hasNextPage),
    loading: query.isFetching,
    error: query.error,
    load,
  };
}

export function withLaterRecords<T extends { readonly id: string }>(first: readonly T[], later: readonly T[]): T[] {
  const known = new Set(first.map(({ id }) => id));
  return [...first, ...later.filter(({ id }) => {
    if (known.has(id)) return false;
    known.add(id);
    return true;
  })];
}
