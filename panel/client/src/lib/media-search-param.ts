export function mediaPositionParam(param: string): string {
  return `${param}At`;
}

export function withMediaParam(search: string, param: string, mediaId: string, atMs?: number): string {
  const params = new URLSearchParams(search);
  params.set(param, mediaId);
  if (atMs === undefined) params.delete(mediaPositionParam(param));
  else params.set(mediaPositionParam(param), String(Math.max(0, Math.round(atMs))));
  return params.toString();
}

export function withoutMediaParam(search: string, param: string): string {
  const params = new URLSearchParams(search);
  params.delete(param);
  params.delete(mediaPositionParam(param));
  return params.toString();
}

export function mediaPositionOf(search: string, param: string): number | null {
  const value = new URLSearchParams(search).get(mediaPositionParam(param));
  if (value === null || !/^\d{1,9}$/.test(value)) return null;
  return Number(value);
}
