const TOKEN_PARAM = 'token';

export function fragmentToken(hash: string): string {
  return new URLSearchParams(hash.replace(/^#/, '')).get(TOKEN_PARAM)?.trim() ?? '';
}
