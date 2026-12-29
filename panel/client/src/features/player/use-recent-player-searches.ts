import { useSyncExternalStore } from 'react';
import {
  recentPlayerSearchesSnapshot,
  rememberRecentPlayer,
  subscribeRecentPlayerSearches,
  type RecentPlayer,
  type RecentPlayerSearch,
} from '@/features/player/recent-player-searches';

function rememberNow(player: RecentPlayer): void {
  rememberRecentPlayer(player, Date.now());
}

export function useRecentPlayerSearches(): [RecentPlayerSearch[], (player: RecentPlayer) => void] {
  const searches = useSyncExternalStore(subscribeRecentPlayerSearches, recentPlayerSearchesSnapshot);
  return [searches, rememberNow];
}
