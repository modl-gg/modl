import { isLoopbackHost, isPrivateHost } from '@/lib/host-scope.ts';

export type ConnectionMode = 'behind-proxy' | 'remote';

export interface ConnectionSnippetValues {
  mode: ConnectionMode;
  url: string;
  apiKey: string;
}

export interface ConnectionUrlPlan {
  primary: string;
  sameMachine: string | null;
  loopbackOnly: boolean;
}

const DEFAULT_HTTP_PORT = '80';

function parseUrl(value: string): URL | null {
  return URL.canParse(value) ? new URL(value) : null;
}

export function planConnectionUrl(panelUrl: string, origin: string): ConnectionUrlPlan {
  const primary = (panelUrl.trim() || origin).replace(/\/+$/, '');
  const url = parseUrl(primary);
  if (!url) return { primary, sameMachine: null, loopbackOnly: false };
  const loopbackOnly = isLoopbackHost(url.hostname);
  const sameMachine = !loopbackOnly && url.protocol === 'http:'
    ? `http://127.0.0.1:${url.port || DEFAULT_HTTP_PORT}`
    : null;
  return { primary, sameMachine, loopbackOnly };
}

export function isPlainHttpToPublicHost(value: string): boolean {
  const url = parseUrl(value);
  return url?.protocol === 'http:' && !isPrivateHost(url.hostname);
}

export function renderConnectionSnippet({ mode, url, apiKey }: ConnectionSnippetValues): string {
  return [
    `mode: ${mode}`,
    '',
    'remote:',
    `  url: ${JSON.stringify(url)}`,
    `  api-key: ${JSON.stringify(apiKey)}`,
  ].join('\n');
}
