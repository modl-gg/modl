export function withMediaParam(search: string, param: string, mediaId: string): string {
  const params = new URLSearchParams(search);
  params.set(param, mediaId);
  return params.toString();
}

export function withoutMediaParam(search: string, param: string): string {
  const params = new URLSearchParams(search);
  params.delete(param);
  return params.toString();
}
