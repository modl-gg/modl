import { useOpenMedia } from '@/features/media/use-media-dialog';

export const VOICE_SEARCH_PARAM = 'voice';

export function useOpenVoiceClip(): (clipId: string, atMs?: number) => void {
  return useOpenMedia(VOICE_SEARCH_PARAM);
}
