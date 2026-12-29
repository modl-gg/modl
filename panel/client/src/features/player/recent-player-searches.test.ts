import test from 'node:test';
import assert from 'node:assert/strict';
import {
  isPlayerOnline,
  readRecentPlayerSearches,
  recentPlayerOf,
  recentPlayerSearchesSnapshot,
  rememberRecentPlayer,
  subscribeRecentPlayerSearches,
  withRecentPlayer,
  type RecentPlayerSearch,
} from './recent-player-searches.ts';

const STORAGE_KEY = 'recentPlayerSearches';
const stored = new Map<string, string>();

Object.defineProperty(globalThis, 'localStorage', {
  configurable: true,
  writable: true,
  value: {
    getItem: (key: string) => stored.get(key) ?? null,
    setItem: (key: string, value: string) => { stored.set(key, value); },
  },
});

function storeRaw(entries: unknown): void {
  stored.set(STORAGE_KEY, JSON.stringify(entries));
}

await test('stored searches read back without the online status saved at lookup time', () => {
  storeRaw([
    { player: { uuid: 'u-1', username: 'Steve', isOnline: true, status: 'Online' }, timestamp: 1 },
    { player: { minecraftUuid: 'u-2', username: 'Alex', online: true, data: { isOnline: true } }, timestamp: 2 },
    { player: { username: 'NoUuid' }, timestamp: 3 },
  ]);

  assert.deepEqual(readRecentPlayerSearches(), [
    { player: { uuid: 'u-2', username: 'Alex' }, timestamp: 2 },
    { player: { uuid: 'u-1', username: 'Steve' }, timestamp: 1 },
  ]);
});

await test('a remembered player keeps only its identity', () => {
  assert.deepEqual(recentPlayerOf({ uuid: 'u-1', username: 'Steve' }), { uuid: 'u-1', username: 'Steve' });
});

await test('a live search result is online by its flag or its status', () => {
  assert.equal(isPlayerOnline({ isOnline: true, status: '' }), true);
  assert.equal(isPlayerOnline({ isOnline: false, status: 'Online' }), true);
  assert.equal(isPlayerOnline({ isOnline: false, status: 'Offline' }), false);
});

await test('remembering a player puts it first, drops its older entry, and keeps at most ten', () => {
  const searches: RecentPlayerSearch[] = Array.from({ length: 10 }, (_, index) => ({
    player: { uuid: `u-${String(index)}`, username: `Player${String(index)}` },
    timestamp: 100 - index,
  }));

  const next = withRecentPlayer(searches, { uuid: 'u-5', username: 'Player5' }, 200);
  assert.equal(next.length, 10);
  assert.deepEqual(next[0], { player: { uuid: 'u-5', username: 'Player5' }, timestamp: 200 });
  assert.equal(next.filter((search) => search.player.uuid === 'u-5').length, 1);

  const added = withRecentPlayer(next, { uuid: 'u-new', username: 'Newcomer' }, 300);
  assert.equal(added.length, 10);
  assert.equal(added[0]?.player.uuid, 'u-new');
  assert.equal(added.some((search) => search.player.uuid === 'u-9'), false);
});

await test('building the next list never touches storage', () => {
  storeRaw([]);
  withRecentPlayer([], { uuid: 'u-1', username: 'Steve' }, 1);
  assert.deepEqual(readRecentPlayerSearches(), []);
});

await test('remembers from two views share one list, reach every subscriber, and are stored', () => {
  storeRaw([]);
  let sidebarNotified = 0;
  let lookupNotified = 0;
  const stopSidebar = subscribeRecentPlayerSearches(() => { sidebarNotified += 1; });
  const stopLookup = subscribeRecentPlayerSearches(() => { lookupNotified += 1; });

  rememberRecentPlayer({ uuid: 'u-1', username: 'Steve' }, 10);
  rememberRecentPlayer({ uuid: 'u-2', username: 'Alex' }, 20);

  const expected = [
    { player: { uuid: 'u-2', username: 'Alex' }, timestamp: 20 },
    { player: { uuid: 'u-1', username: 'Steve' }, timestamp: 10 },
  ];
  assert.deepEqual(recentPlayerSearchesSnapshot(), expected);
  assert.deepEqual(readRecentPlayerSearches(), expected);
  assert.equal(sidebarNotified, 2);
  assert.equal(lookupNotified, 2);

  stopSidebar();
  stopLookup();
  rememberRecentPlayer({ uuid: 'u-3', username: 'Herobrine' }, 30);
  assert.equal(sidebarNotified, 2);
  assert.equal(recentPlayerSearchesSnapshot().length, 3);
});

await test('searches another tab stored while nobody listened are read again', () => {
  const stop = subscribeRecentPlayerSearches(() => undefined);
  storeRaw([]);
  rememberRecentPlayer({ uuid: 'u-1', username: 'Steve' }, 10);
  stop();
  storeRaw([{ player: { uuid: 'u-9', username: 'Notch' }, timestamp: 90 }]);

  const stopAgain = subscribeRecentPlayerSearches(() => undefined);
  assert.deepEqual(recentPlayerSearchesSnapshot(), [{ player: { uuid: 'u-9', username: 'Notch' }, timestamp: 90 }]);
  stopAgain();
});
