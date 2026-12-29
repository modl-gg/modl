let pageName: string | null = null;
const listeners = new Set<() => void>();

export function currentPageName(): string | null {
  return pageName;
}

export function subscribeToPageName(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function setPageName(name: string | null): void {
  if (name === pageName) return;
  pageName = name;
  for (const listener of listeners) listener();
}
