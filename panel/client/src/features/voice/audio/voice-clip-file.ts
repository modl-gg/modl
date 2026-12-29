import { queryOptions, type QueryClient } from '@tanstack/react-query';

export type VoiceClipFileLoader = (context: { readonly client: QueryClient; readonly signal: AbortSignal }) => Promise<Uint8Array<ArrayBuffer>>;

const PANEL_CLIP_FILES_KEY = 'voice-clip-files';
const SHARED_CLIP_FILES_KEY = 'shared-voice-clip-files';

function clipFileQuery<Key extends readonly string[]>(queryKey: Key, load: VoiceClipFileLoader) {
  return queryOptions({
    queryKey,
    queryFn: load,
    retry: false,
    refetchOnWindowFocus: false,
    staleTime: 'static',
    gcTime: 0,
  });
}

export function voiceClipFileQuery(clipId: string, revision: string, load: VoiceClipFileLoader) {
  return clipFileQuery([...voiceClipFilesQueryKey(clipId), revision] as const, load);
}

export function sharedVoiceClipFileQuery(fileUrl: string, load: VoiceClipFileLoader) {
  return clipFileQuery([SHARED_CLIP_FILES_KEY, fileUrl] as const, load);
}

export function voiceClipFilesQueryKey(clipId: string) {
  return [PANEL_CLIP_FILES_KEY, clipId] as const;
}
