export function getAvatarUrl(uuid: string, size = 32): string {
  return `https://mc-heads.net/avatar/${uuid}/${size}`;
}
