export function readSearchParam(search: string, name: string): string {
  return new URLSearchParams(search).get(name)?.trim() ?? '';
}

export function pathWithoutSearchParam(location: string, search: string, name: string): string {
  const params = new URLSearchParams(search);
  params.delete(name);
  const remaining = params.toString();
  return remaining ? `${location}?${remaining}` : location;
}
