import { z } from '@/lib/zod.ts';
import type { PlayerSearchResult } from '@proto/modl/v1/player_panel_pb.ts';
import { parseJsonOrNull } from '@/api/http-error.ts';

const STORAGE_KEY = 'recentPlayerSearches';
const MAX_STORED_SEARCHES = 10;
const ONLINE_STATUS = 'Online';

export interface RecentPlayer {
  uuid: string;
  username: string;
}

export interface RecentPlayerSearch {
  player: RecentPlayer;
  timestamp: number;
}

const optionalText = z.string().optional().catch(undefined);

const storedPlayerSchema = z.object({
  uuid: optionalText,
  minecraftUuid: optionalText,
  username: optionalText,
});

const storedSearchSchema = z.object({
  player: storedPlayerSchema,
  timestamp: z.number(),
});

type StoredSearch = z.infer<typeof storedSearchSchema>;

function normalizeStoredSearch({ player, timestamp }: StoredSearch): RecentPlayerSearch[] {
  const uuid = player.minecraftUuid || player.uuid || '';
  if (uuid === '') return [];
  return [{ player: { uuid, username: player.username ?? '' }, timestamp }];
}

function byNewestFirst(a: RecentPlayerSearch, b: RecentPlayerSearch): number {
  return b.timestamp - a.timestamp;
}

export function readRecentPlayerSearches(): RecentPlayerSearch[] {
  let stored: string | null;
  try {
    stored = localStorage.getItem(STORAGE_KEY);
  } catch {
    return [];
  }
  if (stored === null) return [];
  const parsed = z.array(z.unknown()).safeParse(parseJsonOrNull(stored));
  if (!parsed.success) return [];
  return parsed.data
    .flatMap((entry) => {
      const search = storedSearchSchema.safeParse(entry);
      return search.success ? normalizeStoredSearch(search.data) : [];
    })
    .sort(byNewestFirst);
}

function writeRecentPlayerSearches(searches: RecentPlayerSearch[]): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(searches));
  } catch {
    return;
  }
}

export function recentPlayerOf(result: Pick<PlayerSearchResult, 'uuid' | 'username'>): RecentPlayer {
  return { uuid: result.uuid, username: result.username };
}

export function isPlayerOnline(result: Pick<PlayerSearchResult, 'isOnline' | 'status'>): boolean {
  return result.isOnline || result.status === ONLINE_STATUS;
}

export function withRecentPlayer(searches: RecentPlayerSearch[], player: RecentPlayer, timestamp: number): RecentPlayerSearch[] {
  const others = searches.filter((search) => search.player.uuid !== player.uuid);
  return [{ player, timestamp }, ...others].slice(0, MAX_STORED_SEARCHES);
}

const listeners = new Set<() => void>();
let snapshot: RecentPlayerSearch[] | null = null;

function publish(next: RecentPlayerSearch[]): void {
  snapshot = listeners.size === 0 ? null : next;
  for (const listener of listeners) listener();
}

function reloadFromStorage(event: StorageEvent): void {
  if (event.key === STORAGE_KEY || event.key === null) publish(readRecentPlayerSearches());
}

export function recentPlayerSearchesSnapshot(): RecentPlayerSearch[] {
  snapshot ??= readRecentPlayerSearches();
  return snapshot;
}

export function subscribeRecentPlayerSearches(listener: () => void): () => void {
  if (listeners.size === 0 && typeof window !== 'undefined') {
    window.addEventListener('storage', reloadFromStorage);
  }
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
    if (listeners.size > 0) return;
    snapshot = null;
    if (typeof window !== 'undefined') window.removeEventListener('storage', reloadFromStorage);
  };
}

export function rememberRecentPlayer(player: RecentPlayer, timestamp: number): void {
  const next = withRecentPlayer(recentPlayerSearchesSnapshot(), player, timestamp);
  writeRecentPlayerSearches(next);
  publish(next);
}
