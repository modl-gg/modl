export const PANEL_PLAYERS_PATH = '/v1/panel/players';
export const PANEL_PLAYERS_QUERY_ROOT = [PANEL_PLAYERS_PATH] as const;

const LINKED_PLAYERS_KEY = `${PANEL_PLAYERS_PATH}/linked`;
const LINKED_ACCOUNT_SEARCH_KEY = `${PANEL_PLAYERS_PATH}/find-linked`;

export function playerQueryKey(uuid: string) {
  return [PANEL_PLAYERS_PATH, uuid] as const;
}

export function linkedPlayersQueryKey(uuid: string) {
  return [LINKED_PLAYERS_KEY, uuid] as const;
}

export function linkedAccountSearchQueryKey(minecraftUuid: string) {
  return [LINKED_ACCOUNT_SEARCH_KEY, minecraftUuid] as const;
}

export function playerReplaysQueryKey(uuid: string) {
  return [PANEL_PLAYERS_PATH, uuid, 'replays'] as const;
}

export function laterNotesKey(uuid: string): [string, string, string] {
  return [PANEL_PLAYERS_PATH, uuid, 'notes'];
}

export function laterPunishmentsKey(uuid: string): [string, string, string] {
  return [PANEL_PLAYERS_PATH, uuid, 'punishments'];
}

export function punishmentPreviewQueryKey(uuid: string | undefined, typeOrdinal: number | undefined, offenseLevel: string | null) {
  return [PANEL_PLAYERS_PATH, uuid, 'punishment-preview', typeOrdinal, offenseLevel] as const;
}
