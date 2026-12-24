import { useQuery } from '@tanstack/react-query';
import { ModerationProcessingResponseSchema } from '@proto/modl/v1/live_moderation_panel_pb.ts';
import { LiveVoiceMode } from '@proto/modl/v1/live_moderation_pb.ts';
import { VoiceContextPolicy } from '@proto/modl/v1/voice_pb.ts';
import { protoFetch } from '@/lib/proto-fetch';

export interface ModerationProcessing {
  readonly voiceEvidence: boolean;
  readonly liveVoice: 'off' | 'measure' | 'observe';
  readonly voiceClipSeconds: number;
  readonly voiceClipDays: number;
  readonly voiceLogDays: number;
  readonly chatLogDays: number;
  readonly voiceReportContextSpeakers: number;
  readonly voiceCaptureContextIncluded: boolean;
  readonly transcriptionProvider: string | null;
  readonly chatAnalysisProvider: string | null;
  readonly privacyContact: string;
}

const LIVE_VOICE: Readonly<Record<LiveVoiceMode, ModerationProcessing['liveVoice']>> = {
  [LiveVoiceMode.UNSPECIFIED]: 'off',
  [LiveVoiceMode.OFF]: 'off',
  [LiveVoiceMode.MEASURE]: 'measure',
  [LiveVoiceMode.OBSERVE]: 'observe',
};

const MODERATION_PROCESSING_PATH = '/v1/public/moderation-processing';

export function useModerationProcessing() {
  return useQuery({
    queryKey: [MODERATION_PROCESSING_PATH],
    queryFn: async (): Promise<ModerationProcessing> => {
      const facts = await protoFetch(ModerationProcessingResponseSchema, MODERATION_PROCESSING_PATH);
      return {
        voiceEvidence: facts.voiceEvidence,
        liveVoice: LIVE_VOICE[facts.liveVoiceMode],
        voiceClipSeconds: facts.voiceClipSeconds,
        voiceClipDays: facts.voiceClipDays,
        voiceLogDays: facts.voiceLogDays,
        chatLogDays: facts.chatLogDays,
        voiceReportContextSpeakers: facts.voiceReportContextSpeakers,
        voiceCaptureContextIncluded: facts.voiceContext === VoiceContextPolicy.TARGET_AND_CONVERSATION,
        transcriptionProvider: facts.transcriptionProvider ?? null,
        chatAnalysisProvider: facts.chatReportAnalysis ? facts.aiProvider ?? null : null,
        privacyContact: facts.privacyContact,
      };
    },
    staleTime: 1000 * 60 * 5,
    refetchOnWindowFocus: false,
  });
}
