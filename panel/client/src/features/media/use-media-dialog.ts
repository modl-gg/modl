import { useCallback, useEffect, useRef } from 'react';
import { useLocation, useSearch } from 'wouter';
import { readSearchParam } from '@/lib/navigation/search-param';
import { mediaPositionOf, withMediaParam, withoutMediaParam } from '@/features/media/media-search-param';

const OPENED_IN_PANEL = 'modlMediaDialog';

function pathWithSearch(location: string, search: string): string {
  return search === '' ? location : `${location}?${search}`;
}

function openedInPanel(state: unknown): boolean {
  return typeof state === 'object' && state !== null && OPENED_IN_PANEL in state;
}

export function useOpenMedia(param: string): (mediaId: string, atMs?: number) => void {
  const [location, navigate] = useLocation();
  const search = useSearch();
  return useCallback((mediaId: string, atMs?: number) => {
    const next = withMediaParam(search, param, mediaId, atMs);
    if (readSearchParam(search, param) === mediaId && new URLSearchParams(search).toString() === next) return;
    navigate(pathWithSearch(location, next), { state: { [OPENED_IN_PANEL]: true } });
  }, [location, navigate, param, search]);
}

export interface MediaDialogParam {
  readonly mediaId: string;
  readonly close: () => void;
  readonly panelLink: string;
  readonly atMs: number | null;
}

export function useMediaDialogParam(param: string): MediaDialogParam {
  const [location, navigate] = useLocation();
  const search = useSearch();
  const mediaId = readSearchParam(search, param);
  const closedRef = useRef<string | null>(null);
  useEffect(() => {
    if (mediaId === '') closedRef.current = null;
  }, [mediaId]);
  const close = () => {
    if (closedRef.current === mediaId) return;
    closedRef.current = mediaId;
    if (openedInPanel(window.history.state)) {
      window.history.back();
      return;
    }
    navigate(pathWithSearch(location, withoutMediaParam(search, param)), { replace: true });
  };
  const panelLink = `${window.location.origin}${pathWithSearch(location, withMediaParam(withoutMediaParam(search, param), param, mediaId))}`;
  return { mediaId, close, panelLink, atMs: mediaPositionOf(search, param) };
}
