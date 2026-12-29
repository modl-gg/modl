import { withMediaParam } from '@/features/media/media-search-param.ts';

const REPLAY_LINK_PATH = '/replay';
const REPLAY_LINK_PARAM = 'id';

export const REPLAY_SEARCH_PARAM = 'replay';

export function replayIdFromLink(link: string, origin: string): string | null {
  try {
    const url = new URL(link.trim(), origin);
    if (url.origin !== new URL(origin).origin || url.pathname !== REPLAY_LINK_PATH) return null;
    return url.searchParams.get(REPLAY_LINK_PARAM)?.trim() || null;
  } catch {
    return null;
  }
}

export function withReplayParam(search: string, replayId: string): string {
  return withMediaParam(search, REPLAY_SEARCH_PARAM, replayId);
}

export function panelReplayPath(replayId: string): string {
  return `/panel?${withReplayParam('', replayId)}`;
}
