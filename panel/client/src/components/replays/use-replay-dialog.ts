import { REPLAY_SEARCH_PARAM } from '@/lib/replay-reference';
import { useMediaDialogParam, useOpenMedia } from '@/components/media/use-media-dialog';

export function useOpenReplay(): (replayId: string) => void {
  return useOpenMedia(REPLAY_SEARCH_PARAM);
}

export function useReplayDialogParam(): { readonly replayId: string; readonly close: () => void; readonly panelLink: string } {
  const { mediaId, close, panelLink } = useMediaDialogParam(REPLAY_SEARCH_PARAM);
  return { replayId: mediaId, close, panelLink };
}
