const WHITESPACE = /\s+/g;
const LEADING_HASH = /^#/;

export function typedPunishmentId(input: string): string {
  return input.replace(WHITESPACE, '').replace(LEADING_HASH, '');
}
