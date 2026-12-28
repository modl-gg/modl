import type { QueryClient } from '@tanstack/react-query';
import { apiErrorCode } from '@/lib/http-error';

export const PANEL_VOICE_CLIPS_PATH = '/v1/panel/voice-clips';
const VOICE_CLIP_CHANGED = 'VOICE_CLIP_CHANGED';

export interface VoiceClipRevision {
  readonly id: string;
  readonly revision: string;
}

export class VoiceClipChangedError extends Error {
  constructor() {
    super('The voice clip has changed');
    this.name = 'VoiceClipChangedError';
  }
}

export function voiceClipQueryKey(clipId: string) {
  return [PANEL_VOICE_CLIPS_PATH, clipId] as const;
}

function isClipChanged(error: unknown): boolean {
  return error instanceof VoiceClipChangedError || apiErrorCode(error) === VOICE_CLIP_CHANGED;
}

export async function reloadingChangedClip<Result>(client: QueryClient, clipId: string, load: () => Promise<Result>): Promise<Result> {
  try {
    return await load();
  } catch (error) {
    if (isClipChanged(error)) {
      await client.invalidateQueries({ queryKey: voiceClipQueryKey(clipId), exact: true }, { cancelRefetch: false });
    }
    throw error;
  }
}
