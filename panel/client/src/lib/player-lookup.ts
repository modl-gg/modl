import type { PlayerSearchResult } from '@proto/modl/v1/player_panel_pb.ts';

const UUID_PATTERN = /^[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}$/i;
const MIN_SEARCH_LENGTH = 2;

export interface LookedUpPlayer {
  uuid: string;
  username: string;
}

export function extractPlayerIdentifier(playerText: string): string {
  return playerText.replace(/\s*\([^)]*\).*$/, '').trim();
}

export function isPlayerUuid(identifier: string): boolean {
  return UUID_PATTERN.test(identifier);
}

export function isSearchablePlayerName(identifier: string): boolean {
  return identifier.trim().length >= MIN_SEARCH_LENGTH;
}

export function exactPlayerMatch(
  players: readonly Pick<PlayerSearchResult, 'uuid' | 'username'>[],
  identifier: string,
): LookedUpPlayer | null {
  const normalizedIdentifier = identifier.trim().toLowerCase();
  const match = players.find(
    (player) => player.uuid !== '' && player.username.trim().toLowerCase() === normalizedIdentifier,
  );
  return match === undefined ? null : { uuid: match.uuid, username: match.username };
}
