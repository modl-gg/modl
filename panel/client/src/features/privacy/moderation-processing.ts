import { useQuery } from '@tanstack/react-query';
import { ModerationProcessingResponseSchema } from '@proto/modl/v1/live_moderation_panel_pb.ts';
import { VoiceContextPolicy } from '@proto/modl/v1/voice_pb.ts';
import { protoFetch } from '@/api/proto-fetch';
import type { LiveChatModeId, LiveVoiceModeId } from '@/features/settings/moderation/live-moderation/live-moderation';
import { CHAT_MODES, VOICE_MODES } from '@/features/settings/moderation/live-moderation/live-moderation-modes';

export interface ModerationProcessing {
  readonly voiceEvidence: boolean;
  readonly liveChat: LiveChatModeId;
  readonly liveVoice: LiveVoiceModeId;
  readonly voiceClipSeconds: number;
  readonly voiceClipDays: number;
  readonly voiceLogDays: number;
  readonly chatLogDays: number;
  readonly voiceReportContextSpeakers: number;
  readonly voiceCaptureContextIncluded: boolean;
  readonly transcriptionProvider: string | null;
  readonly screeningProvider: string | null;
  readonly chatReportAnalysisProvider: string | null;
  readonly voiceReportAnalysisProvider: string | null;
  readonly liveChatEscalationProvider: string | null;
  readonly liveVoiceEscalationProvider: string | null;
  readonly privacyContact: string;
}

const MODERATION_PROCESSING_PATH = '/v1/public/moderation-processing';

export function useModerationProcessing() {
  return useQuery({
    queryKey: [MODERATION_PROCESSING_PATH],
    queryFn: async (): Promise<ModerationProcessing> => {
      const facts = await protoFetch(ModerationProcessingResponseSchema, MODERATION_PROCESSING_PATH);
      const aiProvider = facts.aiProvider ?? null;
      return {
        voiceEvidence: facts.voiceEvidence,
        liveChat: CHAT_MODES[facts.liveChatMode],
        liveVoice: VOICE_MODES[facts.liveVoiceMode],
        voiceClipSeconds: facts.voiceClipSeconds,
        voiceClipDays: facts.voiceClipDays,
        voiceLogDays: facts.voiceLogDays,
        chatLogDays: facts.chatLogDays,
        voiceReportContextSpeakers: facts.voiceReportContextSpeakers,
        voiceCaptureContextIncluded: facts.voiceContext === VoiceContextPolicy.TARGET_AND_CONVERSATION,
        transcriptionProvider: facts.transcriptionProvider ?? null,
        screeningProvider: facts.screeningProvider ?? null,
        chatReportAnalysisProvider: facts.chatReportAnalysis ? aiProvider : null,
        voiceReportAnalysisProvider: facts.analyzeVoiceReports ? aiProvider : null,
        liveChatEscalationProvider: facts.liveChatEscalation ? aiProvider : null,
        liveVoiceEscalationProvider: facts.liveVoiceEscalation ? aiProvider : null,
        privacyContact: facts.privacyContact,
      };
    },
    staleTime: 1000 * 60 * 5,
    refetchOnWindowFocus: false,
  });
}
