import { isLoopbackHost } from './host-scope.ts';

const HTTP_PROTOCOLS = new Set(['http:', 'https:']);

export function normalizeHttpOrigin(value: string): string | null {
  const trimmed = value.trim();
  if (!trimmed) return null;

  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return null;
  }

  const isBareOrigin = parsed.pathname === '/' && !parsed.search && !parsed.hash && !trimmed.endsWith('?') && !trimmed.endsWith('#');
  const hasCredentials = Boolean(parsed.username || parsed.password);
  if (!HTTP_PROTOCOLS.has(parsed.protocol) || !isBareOrigin || hasCredentials || !parsed.hostname) {
    return null;
  }
  return parsed.origin;
}

export type PanelUrlWarning = 'local-only' | 'insecure';

export function panelUrlWarning(origin: string): PanelUrlWarning | null {
  let parsed: URL;
  try {
    parsed = new URL(origin);
  } catch {
    return null;
  }
  if (isLoopbackHost(parsed.hostname)) return 'local-only';
  return parsed.protocol === 'http:' ? 'insecure' : null;
}
