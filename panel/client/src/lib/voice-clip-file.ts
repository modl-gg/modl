import { queryOptions } from '@tanstack/react-query';

export type VoiceClipFileLoader = (context: { readonly signal: AbortSignal }) => Promise<Uint8Array<ArrayBuffer>>;

const PANEL_CLIP_FILES_KEY = 'voice-clip-files';
const SHARED_CLIP_FILES_KEY = 'shared-voice-clip-files';

function clipFileQuery(root: string, source: string, load: VoiceClipFileLoader) {
  return queryOptions({
    queryKey: [root, source] as const,
    queryFn: load,
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: 'static',
    gcTime: 0,
  });
}

export function voiceClipFileQuery(clipId: string, load: VoiceClipFileLoader) {
  return clipFileQuery(PANEL_CLIP_FILES_KEY, clipId, load);
}

export function sharedVoiceClipFileQuery(fileUrl: string, load: VoiceClipFileLoader) {
  return clipFileQuery(SHARED_CLIP_FILES_KEY, fileUrl, load);
}

export function voiceClipFileQueryKey(clipId: string) {
  return [PANEL_CLIP_FILES_KEY, clipId] as const;
}
