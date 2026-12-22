export const PLAYER_NAME_PATTERN = /^([A-Za-z0-9_]{1,16}|[.*+][A-Za-z0-9_]{1,15})$/;

export function isPlayerName(name: string): boolean {
  return PLAYER_NAME_PATTERN.test(name);
}
