export const DISPLAY_NAME_MAX_LENGTH = 64;

export function isValidDisplayName(name: string): boolean {
  const trimmed = name.trim();
  return trimmed !== '' && Array.from(trimmed).length <= DISPLAY_NAME_MAX_LENGTH;
}
